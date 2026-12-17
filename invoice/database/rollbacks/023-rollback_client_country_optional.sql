-- =====================================================================
-- Rollback of 023 - Every client needs a country again: client.country_id becomes NOT NULL.
--   SQL Server refuses to change a column that an index depends on: IX_client_country_id is dropped, the column
--   changed and the index created again, in one transaction. The foreign key FK_client_country stays.
--
-- When clients have no country (imported from the customer list without one), the script lists them and stops
-- without changing anything: give them a country (Clients > Edit), then run it again.
-- Run it as an administrator of the database, after the rollback of 024 if it was applied.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'country_id' AND is_nullable = 1)
BEGIN
    IF EXISTS (SELECT 1 FROM dbo.client WHERE country_id IS NULL)
    BEGIN
        SELECT id_client, name, cid
        FROM dbo.client
        WHERE country_id IS NULL
        ORDER BY name;

        THROW 51023, N'Rollback 023 stopped: some clients have no country (listed above). Give them one, then run this script again. Nothing was changed.', 1;
    END;

    BEGIN TRANSACTION;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_client_country_id' AND object_id = OBJECT_ID(N'dbo.client'))
        DROP INDEX IX_client_country_id ON dbo.client;

    ALTER TABLE dbo.client ALTER COLUMN country_id INT NOT NULL;

    CREATE NONCLUSTERED INDEX IX_client_country_id ON dbo.client (country_id);

    COMMIT TRANSACTION;
END;

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'023-migration_client_country_optional.sql';
GO
