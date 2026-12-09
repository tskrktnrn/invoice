// Production environment: identical to test, plus long-term backups (weekly 5 weeks, monthly 12 months, yearly
// 7 years). Fill in the <...> values (DEPLOYMENT_GUIDE.md, first setup). The secrets are read from environment
// variables at deployment time: they are never written in a file.
using 'main.bicep'

param environmentName = 'prod'
param appServiceSku = 'B1'
param databaseSku = 'S0'
param backupRetentionDays = 35
param longTermBackups = true
param registryName = '<registry name>'
param registryResourceGroup = '<registry resource group>'
param sqlAdminGroupName = '<Entra ID group of the SQL administrators>'
param sqlAdminGroupObjectId = '<object id of that group>'
param deployPrincipalId = '<object id of the GitHub deployment service principal>'
param alertEmail = '<support mailbox>'
param timeZone = 'UTC'
param sqlAdminPassword = readEnvironmentVariable('SQL_ADMIN_PASSWORD')
param appDbPassword = readEnvironmentVariable('APP_DB_PASSWORD')
param entraClientId = '<application (client) id of the Entra ID app registration of this environment>'
param entraClientSecret = readEnvironmentVariable('ENTRA_CLIENT_SECRET')
