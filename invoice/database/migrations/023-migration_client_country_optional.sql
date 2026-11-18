-- =====================================================================
-- 023 - Client country optional:
--   * client.country_id becomes NULL-able: a client imported from the customer list of the internal system has no
--     country when the file gives none, or gives one that is not in dbo.country;
--   * SQL Server refuses to change a column that an index depends on: IX_client_country_id is dropped, the column
--     changed and the index created again, in one transaction. The foreign key FK_client_country stays.
-- Run it as an administrator of the database, before starting the new version of the application.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'country_id' AND is_nullable = 0)
BEGIN
    BEGIN TRANSACTION;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_client_country_id' AND object_id = OBJECT_ID(N'dbo.client'))
        DROP INDEX IX_client_country_id ON dbo.client;

    ALTER TABLE dbo.client ALTER COLUMN country_id INT NULL;

    COMMIT TRANSACTION;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_client_country_id' AND object_id = OBJECT_ID(N'dbo.client'))
    CREATE NONCLUSTERED INDEX IX_client_country_id ON dbo.client (country_id);
GO
