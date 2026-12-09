-- =====================================================================
-- 024 - Sign-in with Microsoft Entra ID:
--   * app_user.entra_object_id (NULL-able): the Entra ID object id of the person, the link used at each sign-in.
--     NULL until the first sign-in of an account created before Entra ID (it is then linked by its email).
--     Unique when given: filtered index, because a UNIQUE constraint of SQL Server allows only one NULL;
--   * app_user.password becomes NULL-able: accounts created by Entra ID have no password. The column is no longer
--     read by the application; it stays for now so that the previous version still starts on this schema, and will
--     be dropped by a later migration (with the password hashes it still holds).
-- Run it as an administrator of the database, before starting the new version of the application.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

IF COL_LENGTH(N'dbo.app_user', N'entra_object_id') IS NULL
    ALTER TABLE dbo.app_user ADD entra_object_id NVARCHAR(36) NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'UQ_app_user_entra_object_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
    CREATE UNIQUE NONCLUSTERED INDEX UQ_app_user_entra_object_id ON dbo.app_user (entra_object_id)
        WHERE entra_object_id IS NOT NULL;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.app_user') AND name = N'password' AND is_nullable = 0)
    ALTER TABLE dbo.app_user ALTER COLUMN password NVARCHAR(255) NULL;
GO
