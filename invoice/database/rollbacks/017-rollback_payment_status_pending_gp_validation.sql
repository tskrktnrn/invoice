-- =====================================================================
-- Rollback of 017 - Removes the payment status PENDING GP VALIDATION.
--   When it is still used by the history of a payment, the script stops without changing anything.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

BEGIN TRY
    BEGIN TRANSACTION;

    DELETE FROM dbo.payment_status WHERE code = N'PENDING GP VALIDATION';

    -- The migration is no longer recorded as applied.
    IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
        DELETE FROM dbo.schema_migration WHERE file_name = N'017-migration_payment_status_pending_gp_validation.sql';

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
    IF ERROR_NUMBER() = 547
        THROW 51017, N'Rollback 017 stopped: the status PENDING GP VALIDATION is still used by the history of a payment. Nothing was changed.', 1;
    THROW;
END CATCH;
GO
