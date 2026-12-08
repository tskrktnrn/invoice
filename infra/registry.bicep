// Container registry shared by test and production: the pipeline builds the image once, pushes it here, and the
// two environments run that same image (tag = git commit). Deployed once, before main.bicep.
param location string = resourceGroup().location

@description('Globally unique, letters and digits only, e.g. acrinvoice<company>.')
param name string

@description('Object id of the GitHub deployment identity (service principal): it pushes the images.')
param deployPrincipalId string

var acrPush = '8311e382-0749-4cb8-b61a-304f252e45ec'

resource registry 'Microsoft.ContainerRegistry/registries@2023-07-01' = {
  name: name
  location: location
  sku: {
    name: 'Basic'
  }
  properties: {
    // No shared admin password: the pipeline and App Service sign in with Entra ID.
    adminUserEnabled: false
  }
}

resource deployerPushes 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(registry.id, deployPrincipalId, acrPush)
  scope: registry
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', acrPush)
    principalId: deployPrincipalId
    principalType: 'ServicePrincipal'
  }
}

output loginServer string = registry.properties.loginServer
