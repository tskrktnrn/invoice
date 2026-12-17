-- =====================================================================
-- Rollback of 008 - User status: drops the user_history table, app_user.user_status_id (its index and foreign key)
-- and the user_status table.
--
--   WARNING: the status of each user and the history of the status changes are lost. Inactive users can log in
--   again with the application of that time.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

-- 1. The history table -------------------------------------------------
IF OBJECT_ID(N'dbo.user_history', N'U') IS NOT NULL
BEGIN
    DROP TABLE dbo.user_history;
END;
GO

-- 2. The index and the foreign key -------------------------------------
IF EXISTS (SELECT 1 FROM sys.indexes
           WHERE name = N'IX_app_user_user_status_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    DROP INDEX IX_app_user_user_status_id ON dbo.app_user;
END;

IF EXISTS (SELECT 1 FROM sys.foreign_keys
           WHERE name = N'FK_user_status' AND parent_object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    ALTER TABLE dbo.app_user DROP CONSTRAINT FK_user_status;
END;
GO

-- 3. The column on app_user --------------------------------------------
IF COL_LENGTH(N'dbo.app_user', N'user_status_id') IS NOT NULL
BEGIN
    ALTER TABLE dbo.app_user DROP COLUMN user_status_id;
END;
GO

-- 4. The status table --------------------------------------------------
IF OBJECT_ID(N'dbo.user_status', N'U') IS NOT NULL
BEGIN
    DROP TABLE dbo.user_status;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'008-migration_user_status.sql';
GO
