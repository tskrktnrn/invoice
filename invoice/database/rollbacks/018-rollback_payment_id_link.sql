-- =====================================================================
-- Rollback of 018 - Linked payments: drops IX_payment_id_link, the column payment.id_link and the sequence
-- dbo.seq_id_link (the permission of invoice_app on it goes with it).
--
--   WARNING: the links between payments are lost.
--
-- Run it as an administrator of the database, after the rollbacks of every later migration (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_id_link' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_id_link ON dbo.payment;
GO

IF COL_LENGTH(N'dbo.payment', N'id_link') IS NOT NULL
    ALTER TABLE dbo.payment DROP COLUMN id_link;
GO

IF OBJECT_ID(N'dbo.seq_id_link', N'SO') IS NOT NULL
    DROP SEQUENCE dbo.seq_id_link;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'018-migration_payment_id_link.sql';
GO
