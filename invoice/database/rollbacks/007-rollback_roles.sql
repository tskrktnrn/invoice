-- =====================================================================
-- Rollback of 007 - Roles: drops app_user.role_id (its index and foreign key) and the role table.
--
--   WARNING: the role of each user is lost.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

-- 1. The index and the foreign key -------------------------------------
IF EXISTS (SELECT 1 FROM sys.indexes
           WHERE name = N'IX_app_user_role_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    DROP INDEX IX_app_user_role_id ON dbo.app_user;
END;

IF EXISTS (SELECT 1 FROM sys.foreign_keys
           WHERE name = N'FK_user_role' AND parent_object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    ALTER TABLE dbo.app_user DROP CONSTRAINT FK_user_role;
END;
GO

-- 2. The column on app_user --------------------------------------------
IF COL_LENGTH(N'dbo.app_user', N'role_id') IS NOT NULL
BEGIN
    ALTER TABLE dbo.app_user DROP COLUMN role_id;
END;
GO

-- 3. The role table ----------------------------------------------------
IF OBJECT_ID(N'dbo.role', N'U') IS NOT NULL
BEGIN
    DROP TABLE dbo.role;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'007-migration_roles.sql';
GO
