-- =====================================================================
-- Rollback of 005 - Drops the billing information of the clients: client.billing_address and client.account_number.
--
--   WARNING: the billing addresses and account numbers are lost. Migration 000 creates these columns too: on a
--   database created by 000, this removes columns the application of that time needs.
--
-- Run the rollbacks of every later migration first (newest first): 020 adds an index on account_number that would
-- prevent dropping the column.
-- Safe to run more than once.
-- =====================================================================

IF COL_LENGTH('dbo.client', 'billing_address') IS NOT NULL
BEGIN
    ALTER TABLE dbo.client DROP COLUMN billing_address;
END;
GO

IF COL_LENGTH('dbo.client', 'account_number') IS NOT NULL
BEGIN
    ALTER TABLE dbo.client DROP COLUMN account_number;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'005-migration_add_client_billing_fields.sql';
GO
