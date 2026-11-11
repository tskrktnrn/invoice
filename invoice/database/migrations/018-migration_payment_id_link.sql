-- =====================================================================
-- 018 - Linked payments:
--   * sequence dbo.seq_id_link: one value per group of linked payments;
--   * column payment.id_link (NULL = a payment alone), with its index;
--   * the application account may take the next value of the sequence (NEXT VALUE FOR needs the UPDATE
--     permission, which db_datawriter does not give on a sequence).
-- Run it as an administrator of the database. Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.seq_id_link', N'SO') IS NULL
    CREATE SEQUENCE dbo.seq_id_link AS INT START WITH 1 INCREMENT BY 1;
GO

IF DATABASE_PRINCIPAL_ID(N'invoice_app') IS NOT NULL
    GRANT UPDATE ON OBJECT::dbo.seq_id_link TO invoice_app;
GO

IF COL_LENGTH(N'dbo.payment', N'id_link') IS NULL
    ALTER TABLE dbo.payment ADD id_link INT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_id_link' AND object_id = OBJECT_ID(N'dbo.payment'))
    CREATE NONCLUSTERED INDEX IX_payment_id_link ON dbo.payment (id_link) WHERE id_link IS NOT NULL;
GO
