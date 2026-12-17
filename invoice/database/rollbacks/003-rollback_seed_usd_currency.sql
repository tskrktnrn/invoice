-- =====================================================================
-- Rollback of 003 - Removes the USD currency.
--   Migration 000 seeds USD too. When USD is still used (spreadsheets, payments, GP invoices...), the script stops
--   without changing anything.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

BEGIN TRY
    BEGIN TRANSACTION;

    DELETE FROM dbo.currency WHERE code = N'USD';

    -- The migration is no longer recorded as applied.
    IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
        DELETE FROM dbo.schema_migration WHERE file_name = N'003-migration_seed_usd_currency.sql';

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
    IF ERROR_NUMBER() = 547
        THROW 51003, N'Rollback 003 stopped: the USD currency is still used. Nothing was changed.', 1;
    THROW;
END CATCH;
GO
