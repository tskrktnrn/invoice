-- =====================================================================
-- 022 - Client CID and linked clients:
--   * the column client.account_number is renamed cid (the client ID in the internal system, CID001...). Its unique
--     index is a filtered index on that column (WHERE account_number IS NOT NULL), and SQL Server refuses to rename
--     a column that an index depends on (errors 5074 and 4922): the index is dropped, the column renamed and the
--     index created again as UQ_client_cid (same rule: unique when given), all in one transaction;
--   * sequence dbo.seq_client_id_link: one value per group of linked clients;
--   * column client.id_link (NULL = a client alone), with its index. Linking clients writes this column only:
--     no foreign key is added or changed;
--   * the application account may take the next value of the sequence (NEXT VALUE FOR needs the UPDATE
--     permission, which db_datawriter does not give on a sequence).
--   When the CIDs are not unique yet (020 never ran), the script lists the duplicates and stops: change them in the
--   client list, then run it again.
-- Run it as an administrator of the database, before starting the new version of the application.
-- Safe to run more than once, whatever state a previous run stopped in.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- 1. Rename the column (the indexes that depend on it are dropped first, and created again in step 2).
IF COL_LENGTH(N'dbo.client', N'account_number') IS NOT NULL AND COL_LENGTH(N'dbo.client', N'cid') IS NULL
BEGIN
    BEGIN TRANSACTION;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'UQ_client_account_number' AND object_id = OBJECT_ID(N'dbo.client'))
        DROP INDEX UQ_client_account_number ON dbo.client;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'UQ_client_cid' AND object_id = OBJECT_ID(N'dbo.client'))
        DROP INDEX UQ_client_cid ON dbo.client;

    EXEC sp_rename N'dbo.client.account_number', N'cid', N'COLUMN';

    COMMIT TRANSACTION;
END
GO

-- 2. The unique index on the CID (unique when given: any number of clients can still have none).
IF COL_LENGTH(N'dbo.client', N'cid') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UQ_client_cid' AND object_id = OBJECT_ID(N'dbo.client'))
BEGIN
    IF EXISTS (SELECT cid FROM dbo.client WHERE cid IS NOT NULL GROUP BY cid HAVING COUNT(*) > 1)
    BEGIN
        SELECT cid, COUNT(*) AS clients
        FROM dbo.client
        WHERE cid IS NOT NULL
        GROUP BY cid
        HAVING COUNT(*) > 1;
        THROW 50022, N'CIDs shared by several clients (listed above): change them, then run this script again.', 1;
    END

    CREATE UNIQUE NONCLUSTERED INDEX UQ_client_cid ON dbo.client (cid) WHERE cid IS NOT NULL;
END
GO

-- 3. Linked clients: the sequence, the permission, the column and its index.
IF OBJECT_ID(N'dbo.seq_client_id_link', N'SO') IS NULL
    CREATE SEQUENCE dbo.seq_client_id_link AS INT START WITH 1 INCREMENT BY 1;
GO

IF DATABASE_PRINCIPAL_ID(N'invoice_app') IS NOT NULL
    GRANT UPDATE ON OBJECT::dbo.seq_client_id_link TO invoice_app;
GO

IF COL_LENGTH(N'dbo.client', N'id_link') IS NULL
    ALTER TABLE dbo.client ADD id_link INT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_client_id_link' AND object_id = OBJECT_ID(N'dbo.client'))
    CREATE NONCLUSTERED INDEX IX_client_id_link ON dbo.client (id_link) WHERE id_link IS NOT NULL;
GO
