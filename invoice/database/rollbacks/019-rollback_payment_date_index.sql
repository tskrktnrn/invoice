-- =====================================================================
-- Rollback of 019 - Drops the index IX_payment_date_payment. No data is changed.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_date_payment' AND object_id = OBJECT_ID(N'dbo.payment'))
    DROP INDEX IX_payment_date_payment ON dbo.payment;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'019-migration_payment_date_index.sql';
GO
