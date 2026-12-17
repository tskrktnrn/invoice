-- =====================================================================
-- Rollback of 021 - The payment description becomes optional again: dbo.payment.description allows NULL.
-- No data is changed.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.payment') AND name = N'description' AND is_nullable = 0)
    ALTER TABLE dbo.payment ALTER COLUMN description NVARCHAR(500) NULL;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'021-migration_payment_description_required.sql';
GO
