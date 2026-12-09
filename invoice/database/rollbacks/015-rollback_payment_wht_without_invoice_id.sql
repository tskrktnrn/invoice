-- =====================================================================
-- Rollback of 015 - Payment:
--   * wht_amount is dropped;
--   * invoice_amount and invoice_currency_id become required again (CK_payment_invoice_pair is dropped,
--     CK_payment_invoice_amount and IX_payment_invoice_currency_id are back to their former definition);
--   * invoice_id comes back (NVARCHAR(50) NOT NULL, with IX_payment_invoice_id). Its former values are not known:
--     every payment gets PAYMENT-<id_payment>, as 013 did for GP ids.
--
--   WARNING: the WHT amounts are lost.
--
-- When payments have no invoice amount or currency, the script lists them and stops without changing anything:
-- complete or delete them, then run it again.
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 0. Before 015 the invoice amount and currency were required ---------------

IF EXISTS (SELECT 1 FROM dbo.payment WHERE invoice_amount IS NULL OR invoice_currency_id IS NULL)
BEGIN
    SELECT id_payment, description, received_amount, received_currency_id
    FROM dbo.payment
    WHERE invoice_amount IS NULL OR invoice_currency_id IS NULL
    ORDER BY id_payment;

    RAISERROR (N'Rollback 015 stopped: some payments have no invoice amount or currency (listed above). Complete or delete them, then run this script again. Nothing was changed.', 16, 1);
    SET NOEXEC ON;   -- the rest of the script is not run
END;
GO

-- 1. WHT ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.CK_payment_wht_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_wht_amount;
GO

IF COL_LENGTH(N'dbo.payment', N'wht_amount') IS NOT NULL
    ALTER TABLE dbo.payment DROP COLUMN wht_amount;
GO

-- 2. Invoice amount and currency: required again -------------------------------

IF OBJECT_ID(N'dbo.CK_payment_invoice_pair', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_invoice_pair;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_invoice_currency_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_invoice_currency_id ON dbo.payment;
IF OBJECT_ID(N'dbo.CK_payment_invoice_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment DROP CONSTRAINT CK_payment_invoice_amount;
GO

ALTER TABLE dbo.payment ALTER COLUMN invoice_amount DECIMAL(18,2) NOT NULL;
ALTER TABLE dbo.payment ALTER COLUMN invoice_currency_id INT NOT NULL;
GO

ALTER TABLE dbo.payment ADD CONSTRAINT CK_payment_invoice_amount CHECK (invoice_amount >= 0);
CREATE NONCLUSTERED INDEX IX_payment_invoice_currency_id ON dbo.payment (invoice_currency_id);
GO

-- 3. invoice_id ----------------------------------------------------------------

IF COL_LENGTH(N'dbo.payment', N'invoice_id') IS NULL
    ALTER TABLE dbo.payment ADD invoice_id NVARCHAR(50) NULL;
GO

-- (EXEC: this batch must compile even when the column was not added.)
IF COL_LENGTH(N'dbo.payment', N'invoice_id') IS NOT NULL
    EXEC (N'UPDATE dbo.payment SET invoice_id = CONCAT(N''PAYMENT-'', id_payment) WHERE invoice_id IS NULL;');
GO

IF COLUMNPROPERTY(OBJECT_ID(N'dbo.payment'), N'invoice_id', 'AllowsNull') = 1
    ALTER TABLE dbo.payment ALTER COLUMN invoice_id NVARCHAR(50) NOT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_invoice_id' AND object_id = OBJECT_ID(N'dbo.payment'))
    CREATE NONCLUSTERED INDEX IX_payment_invoice_id ON dbo.payment (invoice_id);
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'015-migration_payment_wht_without_invoice_id.sql';
GO

SET NOEXEC OFF;
GO
