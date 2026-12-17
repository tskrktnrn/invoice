-- =====================================================================
-- Rollback of 020 - Two clients may share an account number again: drops the unique index UQ_client_account_number.
-- No data is changed.
--
-- Run the rollbacks of every later migration first (newest first): 022 renames the column and replaces this index.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UQ_client_account_number' AND object_id = OBJECT_ID(N'dbo.client'))
    DROP INDEX UQ_client_account_number ON dbo.client;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'020-migration_client_account_number_unique.sql';
GO
