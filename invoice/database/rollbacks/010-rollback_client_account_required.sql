-- =====================================================================
-- Rollback of 010 - The account number of a client becomes optional again (NULL allowed). No data is changed.
--
-- Run the rollbacks of every later migration first (newest first): 020 adds an index on account_number that would
-- prevent changing the column.
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'account_number' AND is_nullable = 0)
BEGIN
    ALTER TABLE dbo.client ALTER COLUMN account_number NVARCHAR(100) NULL;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'010-migration_client_account_required.sql';
GO
