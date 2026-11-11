-- =====================================================================
-- 013 - GP invoices get their own table.
--   * new tables: gp_invoice_status, gp_invoice, gp_invoice_status_history
--     (with their reference data: Pending validation / Validated);
--   * payment_details loses gp_id, amount and currency_id and gets gp_invoice_id (required foreign key,
--     unique: a GP invoice belongs to one payment only).
--
-- Existing rows are kept: each payment_details row gives one GP invoice, PENDING VALIDATION,
-- with its gp_id as reference (DETAIL-<id> when it had none), its amount and its currency.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. New tables ---------------------------------------------------------

IF OBJECT_ID(N'dbo.gp_invoice_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice_status (
        id_gp_invoice_status INT IDENTITY(1,1) NOT NULL,
        code                 NVARCHAR(30)      NOT NULL,
        value                NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_gp_invoice_status PRIMARY KEY CLUSTERED (id_gp_invoice_status),
        CONSTRAINT UQ_gp_invoice_status_code UNIQUE (code)
    );
END;
GO

IF OBJECT_ID(N'dbo.gp_invoice', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice (
        id_gp_invoice          INT IDENTITY(1,1) NOT NULL,
        reference              NVARCHAR(50)      NOT NULL,
        amount                 DECIMAL(18,2)     NOT NULL,
        currency_id            INT               NOT NULL,
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_gp_invoice_date_add DEFAULT (SYSDATETIME()),
        date_invoice           DATE              NULL,
        gp_invoice_status_id   INT               NOT NULL,
        CONSTRAINT PK_gp_invoice PRIMARY KEY CLUSTERED (id_gp_invoice),
        CONSTRAINT UQ_gp_invoice_reference UNIQUE (reference),
        CONSTRAINT FK_gp_invoice_currency
            FOREIGN KEY (currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT FK_gp_invoice_status
            FOREIGN KEY (gp_invoice_status_id) REFERENCES dbo.gp_invoice_status (id_gp_invoice_status),
        CONSTRAINT CK_gp_invoice_amount CHECK (amount >= 0)
    );

    CREATE NONCLUSTERED INDEX IX_gp_invoice_currency_id ON dbo.gp_invoice (currency_id);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_id   ON dbo.gp_invoice (gp_invoice_status_id);
END;
GO

IF OBJECT_ID(N'dbo.gp_invoice_status_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice_status_history (
        id_gp_invoice_status_history INT IDENTITY(1,1) NOT NULL,
        gp_invoice_id                INT               NOT NULL,
        gp_invoice_status_id         INT               NOT NULL,
        changed_by_id                INT               NULL,
        note                         NVARCHAR(MAX)     NULL,
        date_add                     DATETIME2(0)      NOT NULL
            CONSTRAINT DF_gp_invoice_status_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_gp_invoice_status_history PRIMARY KEY CLUSTERED (id_gp_invoice_status_history),
        CONSTRAINT FK_gp_invoice_status_history_gp_invoice
            FOREIGN KEY (gp_invoice_id) REFERENCES dbo.gp_invoice (id_gp_invoice),
        CONSTRAINT FK_gp_invoice_status_history_status
            FOREIGN KEY (gp_invoice_status_id) REFERENCES dbo.gp_invoice_status (id_gp_invoice_status),
        CONSTRAINT FK_gp_invoice_status_history_changed_by
            FOREIGN KEY (changed_by_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_gp_invoice_id
        ON dbo.gp_invoice_status_history (gp_invoice_id, date_add);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_status_id
        ON dbo.gp_invoice_status_history (gp_invoice_status_id);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_changed_by_id
        ON dbo.gp_invoice_status_history (changed_by_id) WHERE changed_by_id IS NOT NULL;
END;
GO

-- 2. Reference data -----------------------------------------------------

INSERT INTO dbo.gp_invoice_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'PENDING VALIDATION', N'Pending validation'),
    (N'VALIDATED',          N'Validated')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.gp_invoice_status s WHERE s.code = v.code);
GO

-- 3. payment_details: new column, filled from the former columns ----------

IF COL_LENGTH(N'dbo.payment_details', N'gp_invoice_id') IS NULL
    ALTER TABLE dbo.payment_details ADD gp_invoice_id INT NULL;
GO

-- Run only while the former columns exist (EXEC: the batch must compile once they are gone).
IF COL_LENGTH(N'dbo.payment_details', N'gp_id') IS NOT NULL
EXEC (N'
    BEGIN TRANSACTION;

    INSERT INTO dbo.gp_invoice (reference, amount, currency_id, date_add, gp_invoice_status_id)
    SELECT COALESCE(NULLIF(LTRIM(RTRIM(d.gp_id)), N''''), CONCAT(N''DETAIL-'', d.id_payment_details)),
           d.amount, d.currency_id, d.date_add, s.id_gp_invoice_status
    FROM dbo.payment_details d
    CROSS JOIN dbo.gp_invoice_status s
    WHERE s.code = N''PENDING VALIDATION''
      AND d.gp_invoice_id IS NULL;

    UPDATE d
    SET gp_invoice_id = g.id_gp_invoice
    FROM dbo.payment_details d
    JOIN dbo.gp_invoice g
      ON g.reference = COALESCE(NULLIF(LTRIM(RTRIM(d.gp_id)), N''''), CONCAT(N''DETAIL-'', d.id_payment_details))
    WHERE d.gp_invoice_id IS NULL;

    COMMIT TRANSACTION;
');
GO

-- First row of the history of every GP invoice that has none.
INSERT INTO dbo.gp_invoice_status_history (gp_invoice_id, gp_invoice_status_id, changed_by_id, note, date_add)
SELECT g.id_gp_invoice, g.gp_invoice_status_id, NULL, N'Created by migration 013 from a GP invoice link', g.date_add
FROM dbo.gp_invoice g
WHERE NOT EXISTS (SELECT 1 FROM dbo.gp_invoice_status_history h WHERE h.gp_invoice_id = g.id_gp_invoice);
GO

-- 4. payment_details: former columns removed, new foreign key required -----

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UX_payment_details_gp_id'
           AND object_id = OBJECT_ID(N'dbo.payment_details'))
    DROP INDEX UX_payment_details_gp_id ON dbo.payment_details;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_details_currency_id'
           AND object_id = OBJECT_ID(N'dbo.payment_details'))
    DROP INDEX IX_payment_details_currency_id ON dbo.payment_details;
IF OBJECT_ID(N'dbo.FK_payment_details_currency', N'F') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP CONSTRAINT FK_payment_details_currency;
IF OBJECT_ID(N'dbo.CK_payment_details_amount', N'C') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP CONSTRAINT CK_payment_details_amount;
GO

IF COL_LENGTH(N'dbo.payment_details', N'gp_id') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP COLUMN gp_id;
IF COL_LENGTH(N'dbo.payment_details', N'amount') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP COLUMN amount;
IF COL_LENGTH(N'dbo.payment_details', N'currency_id') IS NOT NULL
    ALTER TABLE dbo.payment_details DROP COLUMN currency_id;
GO

-- Only while still NULL-able: once the unique index exists, the column can no longer be altered.
IF COLUMNPROPERTY(OBJECT_ID(N'dbo.payment_details'), N'gp_invoice_id', 'AllowsNull') = 1
    ALTER TABLE dbo.payment_details ALTER COLUMN gp_invoice_id INT NOT NULL;
GO

IF OBJECT_ID(N'dbo.FK_payment_details_gp_invoice', N'F') IS NULL
    ALTER TABLE dbo.payment_details ADD CONSTRAINT FK_payment_details_gp_invoice
        FOREIGN KEY (gp_invoice_id) REFERENCES dbo.gp_invoice (id_gp_invoice);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UX_payment_details_gp_invoice_id'
               AND object_id = OBJECT_ID(N'dbo.payment_details'))
    CREATE UNIQUE NONCLUSTERED INDEX UX_payment_details_gp_invoice_id ON dbo.payment_details (gp_invoice_id);
GO
