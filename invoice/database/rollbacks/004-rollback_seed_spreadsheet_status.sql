-- =====================================================================
-- Rollback of 004 - Removes the spreadsheet statuses NOT MATCHED, PARTIAL and COMPLETED.
--   Migration 000 seeds PARTIAL and COMPLETED too. When one of them is still used by the history of a spreadsheet,
--   the script stops without changing anything.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

BEGIN TRY
    BEGIN TRANSACTION;

    DELETE FROM dbo.spreadsheet_status WHERE code IN (N'NOT MATCHED', N'PARTIAL', N'COMPLETED');

    -- The migration is no longer recorded as applied.
    IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
        DELETE FROM dbo.schema_migration WHERE file_name = N'004-migration_seed_spreadsheet_status.sql';

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
    IF ERROR_NUMBER() = 547
        THROW 51004, N'Rollback 004 stopped: a status NOT MATCHED, PARTIAL or COMPLETED is still used by the history of a spreadsheet. Nothing was changed.', 1;
    THROW;
END CATCH;
GO
