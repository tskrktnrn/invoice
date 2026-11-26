-- =====================================================================
-- init.sql
-- Creates, for the Invoice Manager on SQL Server:
--   1. the database        db_invoice
--   2. a SQL Server LOGIN  invoice_app   (server level: name + password)
--   3. a database USER     invoice_app   (database level: mapped to the login)
--   4. the permissions     read + write on the tables (nothing more)
--
-- SQL Server rules this script follows:
--   * a login lives on the server, a user lives in ONE database, and the user is mapped to the login;
--   * the password must satisfy the Windows password policy (CHECK_POLICY = ON):
--     at least 8 characters, 3 of 4 kinds (upper case, lower case, digit, symbol),
--     and it must not contain the login name or a part of it ("invoice", "app");
--   * the application account gets the least privileges it needs: it reads and writes data,
--     it never creates or drops tables (the application only validates the schema).
--
-- Run it ONCE as a server administrator (for example "sa"), connected to the server.
-- Then run table.sql, then data.sql. (Migrations 000 to 011 describe the former "spreadsheet" schema: since the rename to
-- "payment", a database is created with table.sql + data.sql; migrations from 012 on apply to such a database.)
-- Safe to run again: nothing is created twice and an existing password is never changed.
--
-- Requirements: the server must accept SQL Server authentication ("SQL Server and Windows
-- Authentication mode"), otherwise a SQL login cannot connect.
-- =====================================================================

USE [master];
GO

-- 1. Database ----------------------------------------------------------
IF DB_ID(N'db_invoice') IS NULL
BEGIN
    CREATE DATABASE [db_invoice];
END;
GO

-- 2. Server login (name + password) ------------------------------------
-- >>> CHANGE THE PASSWORD BELOW (placeholder). The Windows installer never uses this value. <<<
IF NOT EXISTS (SELECT 1 FROM sys.server_principals WHERE name = N'invoice_app')
BEGIN
    CREATE LOGIN [invoice_app]
        WITH PASSWORD         = N'CHANGE_ME_before_use_Aa1!',
             DEFAULT_DATABASE = [db_invoice],
             CHECK_POLICY     = ON,    -- enforce the Windows password policy
             CHECK_EXPIRATION = OFF;   -- a service account must not expire silently
END;
GO

-- 3. Database user, mapped to the login --------------------------------
USE [db_invoice];
GO

IF NOT EXISTS (SELECT 1 FROM sys.database_principals WHERE name = N'invoice_app')
BEGIN
    CREATE USER [invoice_app] FOR LOGIN [invoice_app] WITH DEFAULT_SCHEMA = [dbo];
END;
GO

-- 4. Permissions -------------------------------------------------------
ALTER ROLE [db_datareader] ADD MEMBER [invoice_app];   -- SELECT on every table
ALTER ROLE [db_datawriter] ADD MEMBER [invoice_app];   -- INSERT, UPDATE, DELETE on every table
-- Only if the application itself must run schema migrations, also uncomment:
-- ALTER ROLE [db_ddladmin] ADD MEMBER [invoice_app];
GO

-- 5. Check -------------------------------------------------------------
SELECT  sp.name              AS login_name,
        sp.type_desc         AS login_type,
        sp.default_database_name,
        dp.name              AS database_user,
        r.name               AS database_role
FROM sys.server_principals sp
JOIN sys.database_principals dp ON dp.sid = sp.sid
LEFT JOIN sys.database_role_members drm ON drm.member_principal_id = dp.principal_id
LEFT JOIN sys.database_principals r ON r.principal_id = drm.role_principal_id
WHERE sp.name = N'invoice_app';
GO

-- ---------------------------------------------------------------------
-- Then, in src/main/resources/application.properties (keep your own host and port):
--   spring.datasource.url=jdbc:sqlserver://localhost:1433;databaseName=db_invoice;encrypt=false;trustServerCertificate=true
--   spring.datasource.username=invoice_app
--   spring.datasource.password=<the password chosen above>
-- ---------------------------------------------------------------------
