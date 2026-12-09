-- =====================================================================
-- Rollback of 016 - Payment:
--   * date_payment is renamed date_add again;
--   * received_amount and received_currency_id become optional again, together (both NULL or both set):
--     CK_payment_received_amount allows NULL, CK_payment_received_pair comes back, and IX_payment_received_currency_id
--     is a filtered index again.
-- No data is changed.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. date_payment -> date_add ---------------------------------------------------

IF COL_LENGTH(N'dbo.payment', N'date_payment') IS NOT NULL AND COL_LENGTH(N'dbo.payment', N'date_add') IS NULL
    EXEC sp_rename N'dbo.payment.date_payment', N'date_add', N'COLUMN';
GO

-- 2. Received amount and currency: optional again ---------------------------------

IF OBJECT_ID(N'dbo.CK_payment_received_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_received_amount;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_received_currency_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_received_currency_id ON dbo.payment;
GO

ALTER TABLE dbo.payment ALTER COLUMN received_amount DECIMAL(18,2) NULL;
ALTER TABLE dbo.payment ALTER COLUMN received_currency_id INT NULL;
GO

ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_received_amount
    CHECK (received_amount IS NULL OR received_amount >= 0);
IF OBJECT_ID(N'dbo.CK_payment_received_pair', N'C') IS NULL
    ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_received_pair CHECK (
        (received_amount IS NULL AND received_currency_id IS NULL)
        OR (received_amount IS NOT NULL AND received_currency_id IS NOT NULL)
    );
CREATE NONCLUSTERED INDEX IX_payment_received_currency_id ON dbo.payment (received_currency_id)
    WHERE received_currency_id IS NOT NULL;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'016-migration_payment_date_and_required_received.sql';
GO
