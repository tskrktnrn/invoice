-- =====================================================================
-- Rollback of 013 - GP invoices go back into payment_details:
--   * payment_details gets gp_id, amount and currency_id back (with CK_payment_details_amount,
--     FK_payment_details_currency, IX_payment_details_currency_id and the unique UX_payment_details_gp_id), filled
--     from the GP invoice of each row: gp_id = its reference (NULL for the DETAIL-<id> references 013 made up),
--     amount and currency = its own;
--   * payment_details loses gp_invoice_id;
--   * the tables gp_invoice_status_history, gp_invoice and gp_invoice_status are dropped.
--
--   WARNING: the status, the invoice date and the status history of each GP invoice are lost.
--
-- A GP invoice that no payment detail uses would be lost entirely: when there are some, the script lists them and
-- stops without changing anything. Link them to a payment or delete them, then run it again.
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once, whatever state a previous run stopped in.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 0. Stop when GP invoices would be lost --------------------------------------
-- (Dynamic SQL: gp_invoice_id no longer exists once a previous run went further.)
DECLARE @unused INT = 0;

IF COL_LENGTH(N'dbo.payment_details', N'gp_invoice_id') IS NOT NULL
   AND OBJECT_ID(N'dbo.gp_invoice', N'U') IS NOT NULL
    EXEC sp_executesql
        N'SELECT @unused = COUNT(*) FROM dbo.gp_invoice g
          WHERE NOT EXISTS (SELECT 1 FROM dbo.payment_details d WHERE d.gp_invoice_id = g.id_gp_invoice);',
        N'@unused INT OUTPUT', @unused = @unused OUTPUT;

IF @unused > 0
BEGIN
    EXEC (N'
        SELECT g.id_gp_invoice, g.reference, g.amount, g.date_add
        FROM dbo.gp_invoice g
        WHERE NOT EXISTS (SELECT 1 FROM dbo.payment_details d WHERE d.gp_invoice_id = g.id_gp_invoice)
        ORDER BY g.id_gp_invoice;
    ');
    RAISERROR (N'Rollback 013 stopped: some GP invoices are linked to no payment (listed above) and would be lost. Link them or delete them, then run this script again. Nothing was changed.', 16, 1);
    SET NOEXEC ON;   -- the rest of the script is not run
END;
GO

-- 1. payment_details: the former columns, NULL-able for now -------------------

IF COL_LENGTH(N'dbo.payment_details', N'gp_id') IS NULL
    ALTER TABLE dbo.payment_details ADD gp_id NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.payment_details', N'amount') IS NULL
    ALTER TABLE dbo.payment_details ADD amount DECIMAL(18,2) NULL;
IF COL_LENGTH(N'dbo.payment_details', N'currency_id') IS NULL
    ALTER TABLE dbo.payment_details ADD currency_id INT NULL;
GO

-- 2. Filled from the GP invoices (only while the link exists) ------------------

IF COL_LENGTH(N'dbo.payment_details', N'gp_invoice_id') IS NOT NULL
EXEC (N'
    UPDATE d
    SET d.gp_id       = CASE WHEN g.reference = CONCAT(N''DETAIL-'', d.id_payment_details) THEN NULL ELSE g.reference END,
        d.amount      = g.amount,
        d.currency_id = g.currency_id
    FROM dbo.payment_details d
    JOIN dbo.gp_invoice g ON g.id_gp_invoice = d.gp_invoice_id
    WHERE d.amount IS NULL OR d.currency_id IS NULL;
');
GO

-- 3. payment_details: the link to gp_invoice removed ----------------------------

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UX_payment_details_gp_invoice_id'
           AND object_id = OBJECT_ID(N'dbo.payment_details'))
    DROP INDEX UX_payment_details_gp_invoice_id ON dbo.payment_details;
IF OBJECT_ID(N'dbo.FK_payment_details_gp_invoice', N'F') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP CONSTRAINT FK_payment_details_gp_invoice;
GO

IF COL_LENGTH(N'dbo.payment_details', N'gp_invoice_id') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP COLUMN gp_invoice_id;
GO

-- 4. payment_details: the former columns required, with their constraints and indexes

IF COLUMNPROPERTY(OBJECT_ID(N'dbo.payment_details'), N'amount', 'AllowsNull') = 1
    ALTER TABLE dbo.payment_details ALTER COLUMN amount DECIMAL(18,2) NOT NULL;
IF COLUMNPROPERTY(OBJECT_ID(N'dbo.payment_details'), N'currency_id', 'AllowsNull') = 1
    ALTER TABLE dbo.payment_details ALTER COLUMN currency_id INT NOT NULL;
GO

IF OBJECT_ID(N'dbo.CK_payment_details_amount', N'C') IS NULL
    ALTER TABLE dbo.payment_details ADD CONSTRAINT CK_payment_details_amount CHECK (amount >= 0);
IF OBJECT_ID(N'dbo.FK_payment_details_currency', N'F') IS NULL
    ALTER TABLE dbo.payment_details ADD CONSTRAINT FK_payment_details_currency
        FOREIGN KEY (currency_id) REFERENCES dbo.currency (id_currency);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_details_currency_id'
               AND object_id = OBJECT_ID(N'dbo.payment_details'))
    CREATE NONCLUSTERED INDEX IX_payment_details_currency_id ON dbo.payment_details (currency_id);
-- A GP id belongs to ONE payment only (as rule 006 then 013 did).
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UX_payment_details_gp_id'
               AND object_id = OBJECT_ID(N'dbo.payment_details'))
    CREATE UNIQUE NONCLUSTERED INDEX UX_payment_details_gp_id ON dbo.payment_details (gp_id)
        WHERE gp_id IS NOT NULL;
GO

-- 5. The GP invoice tables ---------------------------------------------------

IF OBJECT_ID(N'dbo.gp_invoice_status_history', N'U') IS NOT NULL
    DROP TABLE dbo.gp_invoice_status_history;
IF OBJECT_ID(N'dbo.gp_invoice', N'U') IS NOT NULL
    DROP TABLE dbo.gp_invoice;
IF OBJECT_ID(N'dbo.gp_invoice_status', N'U') IS NOT NULL
    DROP TABLE dbo.gp_invoice_status;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'013-migration_gp_invoice.sql';
GO

SET NOEXEC OFF;
GO
