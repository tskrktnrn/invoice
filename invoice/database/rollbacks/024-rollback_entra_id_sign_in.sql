-- =====================================================================
-- Rollback of 024 - Sign-in with Microsoft Entra ID:
--   * drops app_user.entra_object_id and its unique index UQ_app_user_entra_object_id. The link between an account
--     and its Entra ID person is lost; if 024 is applied again, each account is linked again by its email at its
--     next sign-in;
--   * app_user.password becomes required again (NOT NULL), as the previous version of the application expects.
--
-- Accounts created by Entra ID have no password. When there are some, the script lists them and stops without
-- changing anything: give them a password (BCrypt hash) or delete them, then run it again.
--
-- 024 is above BASELINE in migrate.sh: once its record is removed, the next run of migrate.sh applies it again.
-- Deploy the previous version of the application, which does not run 024, after this rollback.
-- Run it as an administrator of the database. Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. Stop when accounts have no password -----------------------------------
IF EXISTS (SELECT 1 FROM dbo.app_user WHERE password IS NULL)
BEGIN
    SELECT id_user, email, name, date_add
    FROM dbo.app_user
    WHERE password IS NULL
    ORDER BY id_user;

    RAISERROR (N'Rollback 024 stopped: some accounts have no password (listed above), and before 024 it was required. Give them one or delete them, then run this script again. Nothing was changed.', 16, 1);
    SET NOEXEC ON;   -- the rest of the script is not run
END;
GO

-- 2. The password is required again ---------------------------------------
IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.app_user') AND name = N'password' AND is_nullable = 1)
    ALTER TABLE dbo.app_user ALTER COLUMN password NVARCHAR(255) NOT NULL;
GO

-- 3. The Entra ID object id: index first, then the column ------------------
IF EXISTS (SELECT 1 FROM sys.indexes
           WHERE name = N'UQ_app_user_entra_object_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
    DROP INDEX UQ_app_user_entra_object_id ON dbo.app_user;
GO

IF COL_LENGTH(N'dbo.app_user', N'entra_object_id') IS NOT NULL
    ALTER TABLE dbo.app_user DROP COLUMN entra_object_id;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'024-migration_entra_id_sign_in.sql';
GO

SET NOEXEC OFF;
GO
