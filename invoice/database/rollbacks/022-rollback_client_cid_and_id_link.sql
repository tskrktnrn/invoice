-- =====================================================================
-- Rollback of 022 - Client CID and linked clients:
--   * drops IX_client_id_link, the column client.id_link and the sequence dbo.seq_client_id_link (the permission of
--     invoice_app on it goes with it);
--   * renames client.cid back to account_number. SQL Server refuses to rename a column that a filtered index depends
--     on: UQ_client_cid is dropped and the column renamed in one transaction, then the unique index of migration 020
--     (UQ_client_account_number, unique when given) is created again.
--
--   WARNING: the links between clients are lost.
--
-- Run it as an administrator of the database, after the rollback of 023.
-- Safe to run more than once, whatever state a previous run stopped in.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. Linked clients: the index, the column and the sequence.
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_client_id_link' AND object_id = OBJECT_ID(N'dbo.client'))
    DROP INDEX IX_client_id_link ON dbo.client;
GO

IF COL_LENGTH(N'dbo.client', N'id_link') IS NOT NULL
    ALTER TABLE dbo.client DROP COLUMN id_link;
GO

IF OBJECT_ID(N'dbo.seq_client_id_link', N'SO') IS NOT NULL
    DROP SEQUENCE dbo.seq_client_id_link;
GO

-- 2. Rename the column back (the index that depends on it is dropped first, and created again in step 3).
IF COL_LENGTH(N'dbo.client', N'cid') IS NOT NULL AND COL_LENGTH(N'dbo.client', N'account_number') IS NULL
BEGIN
    BEGIN TRANSACTION;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'UQ_client_cid' AND object_id = OBJECT_ID(N'dbo.client'))
        DROP INDEX UQ_client_cid ON dbo.client;

    EXEC sp_rename N'dbo.client.cid', N'account_number', N'COLUMN';

    COMMIT TRANSACTION;
END
GO

-- 3. The unique index of migration 020 (the values are already unique: UQ_client_cid enforced it).
IF COL_LENGTH(N'dbo.client', N'account_number') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UQ_client_account_number' AND object_id = OBJECT_ID(N'dbo.client'))
    CREATE UNIQUE NONCLUSTERED INDEX UQ_client_account_number ON dbo.client (account_number)
        WHERE account_number IS NOT NULL;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'022-migration_client_cid_and_id_link.sql';
GO
