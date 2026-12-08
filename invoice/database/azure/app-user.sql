-- =====================================================================
-- app-user.sql - the application account of an Azure SQL database (once per environment: test, production)
--
-- invoice_app is a user of db_invoice only (contained user: no server login) that reads and writes data. It cannot
-- change the schema: schema changes are made by database/migrate.sh, run by the pipeline under the Entra ID admin.
-- Its password is the Key Vault secret "db-password" (written by infra/main.bicep), read by App Service.
--
-- Run it connected to db_invoice as the Entra ID admin of the server (DEPLOYMENT_GUIDE.md, first setup):
--   sqlcmd -S <server>.database.windows.net -d db_invoice --authentication-method ActiveDirectoryDefault -b \
--          -v APP_PASSWORD="$(az keyvault secret show --vault-name <vault> -n db-password --query value -o tsv)" \
--          -i database/azure/app-user.sql
-- Safe to run again; it then also sets the password again (after a rotation of the Key Vault secret).
-- =====================================================================

IF NOT EXISTS (SELECT 1 FROM sys.database_principals WHERE name = N'invoice_app')
    CREATE USER [invoice_app] WITH PASSWORD = N'$(APP_PASSWORD)', DEFAULT_SCHEMA = [dbo];
ELSE
    ALTER USER [invoice_app] WITH PASSWORD = N'$(APP_PASSWORD)';
GO

ALTER ROLE [db_datareader] ADD MEMBER [invoice_app];   -- SELECT on every table
ALTER ROLE [db_datawriter] ADD MEMBER [invoice_app];   -- INSERT, UPDATE, DELETE on every table
GO
