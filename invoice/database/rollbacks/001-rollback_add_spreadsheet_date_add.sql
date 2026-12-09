-- =====================================================================
-- Rollback of 001 - spreadsheet.date_add.
--   Drops the column spreadsheet.date_add, and its default DF_spreadsheet_date_add when there is one.
--
--   WARNING: the creation dates of the spreadsheets are lost. Migration 000 creates this column too: on a database
--   created by 000, this removes a column the application of that time needs.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

IF EXISTS (SELECT 1 FROM sys.default_constraints
           WHERE name = N'DF_spreadsheet_date_add' AND parent_object_id = OBJECT_ID(N'dbo.spreadsheet'))
BEGIN
    ALTER TABLE dbo.spreadsheet DROP CONSTRAINT DF_spreadsheet_date_add;
END;
GO

IF COL_LENGTH(N'dbo.spreadsheet', N'date_add') IS NOT NULL
BEGIN
    ALTER TABLE dbo.spreadsheet DROP COLUMN date_add;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'001-migration_add_spreadsheet_date_add.sql';
GO
