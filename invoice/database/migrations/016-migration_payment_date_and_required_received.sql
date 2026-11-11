-- =====================================================================
-- 016 - Payment:
--   * date_add is renamed date_payment (the date of the payment, entered by the user);
--   * received_amount and received_currency_id become required (NOT NULL).
-- Stops with a message, and changes nothing, if a payment has no received amount or currency:
-- complete or delete those payments first.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. date_add -> date_payment -------------------------------------------------

IF COL_LENGTH(N'dbo.payment', N'date_add') IS NOT NULL AND COL_LENGTH(N'dbo.payment', N'date_payment') IS NULL
    EXEC sp_rename N'dbo.payment.date_add', N'date_payment', N'COLUMN';
GO

-- 2. Received amount and currency: required ------------------------------------

IF EXISTS (SELECT 1 FROM dbo.payment WHERE received_amount IS NULL OR received_currency_id IS NULL)
BEGIN
    RAISERROR (N'Migration 016 stopped: some payments have no received amount or currency. Complete or delete them, then run it again.', 16, 1);
    SET NOEXEC ON;   -- the rest of the script is not run
END;
GO

IF OBJECT_ID(N'dbo.CK_payment_received_pair', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_received_pair;
IF OBJECT_ID(N'dbo.CK_payment_received_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_received_amount;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_received_currency_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_received_currency_id ON dbo.payment;
GO

ALTER TABLE dbo.payment ALTER COLUMN received_amount DECIMAL(18,2) NOT NULL;
ALTER TABLE dbo.payment ALTER COLUMN received_currency_id INT NOT NULL;
GO

ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_received_amount CHECK (received_amount >= 0);
CREATE NONCLUSTERED INDEX IX_payment_received_currency_id ON dbo.payment (received_currency_id);
GO

SET NOEXEC OFF;
GO
