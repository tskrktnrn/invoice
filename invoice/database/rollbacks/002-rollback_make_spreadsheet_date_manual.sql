-- =====================================================================
-- Rollback of 002 - Spreadsheet creation dates are filled by the database again:
--   the default DF_spreadsheet_date_add (SYSDATETIME()) is put back on spreadsheet.date_add.
--   Existing dates are not changed.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

IF COL_LENGTH(N'dbo.spreadsheet', N'date_add') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.default_constraints
                   WHERE name = N'DF_spreadsheet_date_add' AND parent_object_id = OBJECT_ID(N'dbo.spreadsheet'))
BEGIN
    ALTER TABLE dbo.spreadsheet
        ADD CONSTRAINT DF_spreadsheet_date_add DEFAULT (SYSDATETIME()) FOR date_add;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'002-migration_make_spreadsheet_date_manual.sql';
GO
