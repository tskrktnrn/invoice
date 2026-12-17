-- =====================================================================
-- Rollback of 006 - A GP invoice id may be shared by several spreadsheets again:
--   1. removes the NOT RESOLVED status;
--   2. replaces the UNIQUE index on spreadsheet_details.gp_id by the plain one of migration 000.
--
-- All in one transaction: when NOT RESOLVED is still used by the history of a spreadsheet, the script stops without
-- changing anything.
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

BEGIN TRY
    BEGIN TRANSACTION;

    DELETE FROM dbo.spreadsheet_status WHERE code = N'NOT RESOLVED';

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'UX_spreadsheet_details_gp_id'
                 AND object_id = OBJECT_ID(N'dbo.spreadsheet_details'))
    BEGIN
        DROP INDEX UX_spreadsheet_details_gp_id ON dbo.spreadsheet_details;
    END;

    IF OBJECT_ID(N'dbo.spreadsheet_details', N'U') IS NOT NULL
       AND NOT EXISTS (SELECT 1 FROM sys.indexes
                       WHERE name = N'IX_spreadsheet_details_gp_id'
                         AND object_id = OBJECT_ID(N'dbo.spreadsheet_details'))
    BEGIN
        CREATE NONCLUSTERED INDEX IX_spreadsheet_details_gp_id
            ON dbo.spreadsheet_details (gp_id)
            WHERE gp_id IS NOT NULL;
    END;

    -- The migration is no longer recorded as applied.
    IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
        DELETE FROM dbo.schema_migration WHERE file_name = N'006-migration_unique_gp_id.sql';

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
    IF ERROR_NUMBER() = 547
        THROW 51006, N'Rollback 006 stopped: the NOT RESOLVED status is still used by the history of a spreadsheet. Nothing was changed.', 1;
    THROW;
END CATCH;
GO
