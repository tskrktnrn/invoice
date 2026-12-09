// One environment of the Invoice Manager (test or production): the two are deployed from this same file, each in its
// own resource group, so they are identical except for the parameters (test.bicepparam, prod.bicepparam).
//
//   App Service (Linux container) --(managed identity)--> Key Vault: database password
//          |  mounts /mnt/uploads                    --> Container registry: image (registry.bicep, shared)
//          v                                          --> Application Insights: requests, errors, logs
//   Azure Files share "attachments"      Azure SQL Database db_invoice (S0), user invoice_app (read/write only)
//
// See DEPLOYMENT_GUIDE.md for the order of the first setup.
targetScope = 'resourceGroup'

@description('test or prod: part of every resource name.')
@allowed([
  'test'
  'prod'
])
param environmentName string

param location string = resourceGroup().location

@description('Start of the resource names (lower case letters and digits).')
@minLength(3)
@maxLength(8)
param prefix string = 'invoice'

@description('App Service plan size. B1 = 1 core, 1.75 GB.')
param appServiceSku string = 'B1'

@description('Database size (DTU model). S0 = 10 DTU, 250 GB.')
param databaseSku string = 'S0'

@description('Days of point-in-time restore of the database (7 to 35).')
@minValue(7)
@maxValue(35)
param backupRetentionDays int = 35

@description('Long-term backups of the database (weekly, monthly, yearly). Recommended in production.')
param longTermBackups bool = false

@description('Size of the attachments share, in GB.')
param attachmentsQuotaGb int = 100

@description('Shared container registry (registry.bicep): its name and resource group.')
param registryName string
param registryResourceGroup string

@description('Image to run. Keep the placeholder at the first setup; afterwards give the image deployed now (DEPLOYMENT_GUIDE.md), or the pipeline has to deploy again.')
param containerImage string = 'mcr.microsoft.com/appsvc/staticsite:latest'

@description('Entra ID group that administers the SQL server: the database administrators and the GitHub deployment identity (it runs the migrations).')
param sqlAdminGroupName string
param sqlAdminGroupObjectId string

@description('Object id of the GitHub deployment identity (service principal): it deploys the image and opens the SQL firewall to its runner during the migrations.')
param deployPrincipalId string

@description('Who receives the alerts (Finance application support).')
param alertEmail string

@description('Time zone of the application (IANA name), e.g. Africa/Johannesburg.')
param timeZone string = 'UTC'

@description('Break-glass SQL administrator password (the SQL server requires one). Stored in Key Vault; nobody uses it day to day.')
@secure()
param sqlAdminPassword string

@description('Password of invoice_app, the application account. Stored in Key Vault as db-password.')
@secure()
param appDbPassword string

@description('Application (client) id of the Entra ID app registration of this environment: sign-in of the users, with the app roles ADMINISTRATOR and MEMBER.')
param entraClientId string

@description('Client secret of that app registration. Stored in Key Vault as entra-client-secret. It expires: renew it before (DEPLOYMENT_GUIDE.md).')
@secure()
param entraClientSecret string

var name = '${prefix}-${environmentName}'
var suffix = take(uniqueString(resourceGroup().id), 6)
var uploadsPath = '/mnt/uploads'

// Built-in roles
var keyVaultSecretsUser = '4633458b-17de-408a-b874-0445c86b69e6'
var websiteContributor = 'de139f84-1756-47ae-9be6-808fbbe84772'
var sqlServerContributor = '6d8ee4ec-f05a-4a1d-8b00-a9b17e38b437'

// ---------------------------------------------------------------- monitoring
resource logs 'Microsoft.OperationalInsights/workspaces@2022-10-01' = {
  name: 'log-${name}'
  location: location
  properties: {
    sku: {
      name: 'PerGB2018'
    }
    retentionInDays: 90
  }
}

resource insights 'Microsoft.Insights/components@2020-02-02' = {
  name: 'appi-${name}'
  location: location
  kind: 'web'
  properties: {
    Application_Type: 'web'
    WorkspaceResourceId: logs.id
  }
}

// ---------------------------------------------------------------- secrets
resource vault 'Microsoft.KeyVault/vaults@2023-07-01' = {
  name: 'kv-${name}-${suffix}'
  location: location
  properties: {
    tenantId: subscription().tenantId
    sku: {
      family: 'A'
      name: 'standard'
    }
    enableRbacAuthorization: true
    enableSoftDelete: true
    softDeleteRetentionInDays: 90
    enablePurgeProtection: true
  }
}

resource dbPasswordSecret 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: vault
  name: 'db-password'
  properties: {
    value: appDbPassword
  }
}

resource sqlAdminSecret 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: vault
  name: 'sql-admin-password'
  properties: {
    value: sqlAdminPassword
  }
}

resource entraSecret 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = {
  parent: vault
  name: 'entra-client-secret'
  properties: {
    value: entraClientSecret
  }
}

// ---------------------------------------------------------------- attachments
resource storage 'Microsoft.Storage/storageAccounts@2023-01-01' = {
  name: 'st${prefix}${environmentName}${suffix}'
  location: location
  kind: 'StorageV2'
  sku: {
    name: 'Standard_LRS'
  }
  properties: {
    minimumTlsVersion: 'TLS1_2'
    supportsHttpsTrafficOnly: true
    allowBlobPublicAccess: false
    // App Service mounts Azure Files with the account key.
    allowSharedKeyAccess: true
  }
}

resource fileService 'Microsoft.Storage/storageAccounts/fileServices@2023-01-01' = {
  parent: storage
  name: 'default'
  properties: {
    // A deleted share can be recovered for 30 days.
    shareDeleteRetentionPolicy: {
      enabled: true
      days: 30
    }
  }
}

resource share 'Microsoft.Storage/storageAccounts/fileServices/shares@2023-01-01' = {
  parent: fileService
  name: 'attachments'
  properties: {
    shareQuota: attachmentsQuotaGb
  }
}

// ---------------------------------------------------------------- database
resource sqlServer 'Microsoft.Sql/servers@2021-11-01' = {
  name: 'sql-${name}-${suffix}'
  location: location
  properties: {
    administratorLogin: 'invoice_sqladmin'
    administratorLoginPassword: sqlAdminPassword
    minimalTlsVersion: '1.2'
    publicNetworkAccess: 'Enabled'
    administrators: {
      administratorType: 'ActiveDirectory'
      principalType: 'Group'
      login: sqlAdminGroupName
      sid: sqlAdminGroupObjectId
      tenantId: subscription().tenantId
      // false: invoice_app signs in with a password (SQL authentication).
      azureADOnlyAuthentication: false
    }
  }
}

// App Service has no fixed outbound address without a virtual network: allow Azure services. The pipeline adds its
// runner's address only while it runs the migrations.
resource allowAzure 'Microsoft.Sql/servers/firewallRules@2021-11-01' = {
  parent: sqlServer
  name: 'AllowAllWindowsAzureIps'
  properties: {
    startIpAddress: '0.0.0.0'
    endIpAddress: '0.0.0.0'
  }
}

resource database 'Microsoft.Sql/servers/databases@2021-11-01' = {
  parent: sqlServer
  name: 'db_invoice'
  location: location
  sku: {
    name: databaseSku
    tier: 'Standard'
  }
  properties: {
    collation: 'SQL_Latin1_General_CP1_CI_AS'
    requestedBackupStorageRedundancy: 'Geo'
  }
}

resource shortTermBackups 'Microsoft.Sql/servers/databases/backupShortTermRetentionPolicies@2021-11-01' = {
  parent: database
  name: 'default'
  properties: {
    retentionDays: backupRetentionDays
  }
}

resource longTermBackupPolicy 'Microsoft.Sql/servers/databases/backupLongTermRetentionPolicies@2021-11-01' = if (longTermBackups) {
  parent: database
  name: 'default'
  properties: {
    weeklyRetention: 'P5W'
    monthlyRetention: 'P12M'
    yearlyRetention: 'P7Y'
    weekOfYear: 1
  }
}

// ---------------------------------------------------------------- application
resource plan 'Microsoft.Web/serverfarms@2022-09-01' = {
  name: 'asp-${name}'
  location: location
  kind: 'linux'
  sku: {
    name: appServiceSku
  }
  properties: {
    reserved: true
  }
}

resource app 'Microsoft.Web/sites@2022-09-01' = {
  name: 'app-${name}-${suffix}'
  location: location
  kind: 'app,linux,container'
  identity: {
    type: 'SystemAssigned'
  }
  properties: {
    serverFarmId: plan.id
    httpsOnly: true
    // Sessions live in the memory of the instance.
    clientAffinityEnabled: true
    siteConfig: {
      linuxFxVersion: 'DOCKER|${containerImage}'
      acrUseManagedIdentityCreds: true
      alwaysOn: true
      ftpsState: 'Disabled'
      minTlsVersion: '1.2'
      http20Enabled: true
      healthCheckPath: '/login'
      appSettings: [
        {
          name: 'WEBSITES_PORT'
          value: '8080'
        }
        {
          name: 'WEBSITES_ENABLE_APP_SERVICE_STORAGE'
          value: 'false'
        }
        {
          name: 'WEBSITES_CONTAINER_START_TIME_LIMIT'
          value: '600'
        }
        {
          name: 'SPRING_PROFILES_ACTIVE'
          value: 'prod'
        }
        {
          name: 'DB_URL'
          value: 'jdbc:sqlserver://${sqlServer.properties.fullyQualifiedDomainName}:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=false;hostNameInCertificate=*.database.windows.net;loginTimeout=30'
        }
        {
          name: 'DB_USERNAME'
          value: 'invoice_app'
        }
        {
          // Read by App Service with the managed identity: the value never appears in the configuration.
          name: 'DB_PASSWORD'
          value: '@Microsoft.KeyVault(VaultName=${vault.name};SecretName=${dbPasswordSecret.name})'
        }
        {
          name: 'INVOICE_UPLOAD_DIR'
          value: uploadsPath
        }
        {
          // Sign-in with Entra ID: users of this tenant only.
          name: 'ENTRA_TENANT_ID'
          value: tenant().tenantId
        }
        {
          name: 'ENTRA_CLIENT_ID'
          value: entraClientId
        }
        {
          name: 'ENTRA_CLIENT_SECRET'
          value: '@Microsoft.KeyVault(VaultName=${vault.name};SecretName=${entraSecret.name})'
        }
        {
          name: 'APPLICATIONINSIGHTS_CONNECTION_STRING'
          value: insights.properties.ConnectionString
        }
        {
          name: 'TZ'
          value: timeZone
        }
      ]
      azureStorageAccounts: {
        attachments: {
          type: 'AzureFiles'
          protocol: 'Smb'
          accountName: storage.name
          shareName: share.name
          mountPath: uploadsPath
          accessKey: storage.listKeys().keys[0].value
        }
      }
    }
  }
}

// No FTP and no publishing password: deployments go through Azure sign-in only.
resource ftpPolicy 'Microsoft.Web/sites/basicPublishingCredentialsPolicies@2022-09-01' = {
  parent: app
  name: 'ftp'
  properties: {
    allow: false
  }
}

resource scmPolicy 'Microsoft.Web/sites/basicPublishingCredentialsPolicies@2022-09-01' = {
  parent: app
  name: 'scm'
  properties: {
    allow: false
  }
}

// ---------------------------------------------------------------- access
resource appReadsSecrets 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(vault.id, app.id, keyVaultSecretsUser)
  scope: vault
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', keyVaultSecretsUser)
    principalId: app.identity.principalId
    principalType: 'ServicePrincipal'
  }
}

module appPullsImages 'modules/acr-pull.bicep' = {
  name: 'acr-pull-${name}'
  scope: resourceGroup(registryResourceGroup)
  params: {
    registryName: registryName
    principalId: app.identity.principalId
  }
}

resource deployerDeploysApp 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(app.id, deployPrincipalId, websiteContributor)
  scope: app
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', websiteContributor)
    principalId: deployPrincipalId
    principalType: 'ServicePrincipal'
  }
}

resource deployerOpensFirewall 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(sqlServer.id, deployPrincipalId, sqlServerContributor)
  scope: sqlServer
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', sqlServerContributor)
    principalId: deployPrincipalId
    principalType: 'ServicePrincipal'
  }
}

// ---------------------------------------------------------------- alerts
resource support 'Microsoft.Insights/actionGroups@2023-01-01' = {
  name: 'ag-${name}'
  location: 'global'
  properties: {
    groupShortName: take('inv${environmentName}', 12)
    enabled: true
    emailReceivers: [
      {
        name: 'support'
        emailAddress: alertEmail
        useCommonAlertSchema: true
      }
    ]
  }
}

var alerts = [
  {
    name: 'server-errors'
    description: 'More than 5 server errors (HTTP 5xx) in 15 minutes.'
    scope: app.id
    metric: 'Http5xx'
    operator: 'GreaterThan'
    threshold: 5
    aggregation: 'Total'
  }
  {
    name: 'health-check'
    description: 'The application does not answer its health check (/login).'
    scope: app.id
    metric: 'HealthCheckStatus'
    operator: 'LessThan'
    threshold: 100
    aggregation: 'Average'
  }
  {
    name: 'database-load'
    description: 'The database uses more than 90% of its DTU.'
    scope: database.id
    metric: 'dtu_consumption_percent'
    operator: 'GreaterThan'
    threshold: 90
    aggregation: 'Average'
  }
  {
    name: 'database-storage'
    description: 'The database is more than 85% full.'
    scope: database.id
    metric: 'storage_percent'
    operator: 'GreaterThan'
    threshold: 85
    aggregation: 'Maximum'
  }
]

resource metricAlerts 'Microsoft.Insights/metricAlerts@2018-03-01' = [for alert in alerts: {
  name: '${name}-${alert.name}'
  location: 'global'
  properties: {
    description: alert.description
    severity: 2
    enabled: true
    scopes: [
      alert.scope
    ]
    evaluationFrequency: 'PT5M'
    windowSize: 'PT15M'
    criteria: {
      'odata.type': 'Microsoft.Azure.Monitor.SingleResourceMultipleMetricCriteria'
      allOf: [
        {
          name: alert.name
          criterionType: 'StaticThresholdCriterion'
          metricName: alert.metric
          operator: alert.operator
          threshold: alert.threshold
          timeAggregation: alert.aggregation
        }
      ]
    }
    actions: [
      {
        actionGroupId: support.id
      }
    ]
  }
}]

// For the GitHub environment variables (DEPLOYMENT_GUIDE.md).
output webAppName string = app.name
output appUrl string = 'https://${app.properties.defaultHostName}'
output sqlServerName string = sqlServer.name
output sqlServerHost string = sqlServer.properties.fullyQualifiedDomainName
output keyVaultName string = vault.name
output storageAccountName string = storage.name
