-- =====================================================================
-- 015 - Payment:
--   * invoice_id is removed (a payment is shown by its client and its date);
--   * invoice_amount and invoice_currency_id become optional, together (both NULL or both set),
--     and the invoice currency can be any currency;
--   * new column wht_amount (withholding tax, free amount, optional).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. invoice_id ----------------------------------------------------------

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_invoice_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_invoice_id ON dbo.payment;
GO

IF COL_LENGTH(N'dbo.payment', N'invoice_id') IS NOT NULL
    ALTER TABLE dbo.payment DROP COLUMN invoice_id;
GO

-- 2. Invoice amount and currency: optional, together ----------------------

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_invoice_currency_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_invoice_currency_id ON dbo.payment;
IF OBJECT_ID(N'dbo.CK_payment_invoice_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_invoice_amount;
GO

ALTER TABLE dbo.payment ALTER COLUMN invoice_amount DECIMAL(18,2) NULL;
ALTER TABLE dbo.payment ALTER COLUMN invoice_currency_id INT NULL;
GO

ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_invoice_amount
    CHECK (invoice_amount IS NULL OR invoice_amount >= 0);
CREATE NONCLUSTERED INDEX IX_payment_invoice_currency_id ON dbo.payment (invoice_currency_id)
    WHERE invoice_currency_id IS NOT NULL;
GO

IF OBJECT_ID(N'dbo.CK_payment_invoice_pair', N'C') IS NULL
    ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_invoice_pair CHECK (
        (invoice_amount IS NULL AND invoice_currency_id IS NULL)
        OR (invoice_amount IS NOT NULL AND invoice_currency_id IS NOT NULL)
    );
GO

-- 3. WHT -------------------------------------------------------------------

IF COL_LENGTH(N'dbo.payment', N'wht_amount') IS NULL
    ALTER TABLE dbo.payment ADD wht_amount DECIMAL(18,2) NULL;
GO

IF OBJECT_ID(N'dbo.CK_payment_wht_amount', N'C') IS NULL
    ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_wht_amount CHECK (wht_amount IS NULL OR wht_amount >= 0);
GO
