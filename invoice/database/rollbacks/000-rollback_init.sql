-- =====================================================================
-- Rollback of 000 - Initial schema (the former "spreadsheet" schema).
--   Drops every table migration 000 created: spreadsheet_attachments, spreadsheet_history, spreadsheet_details,
--   spreadsheet, app_user, client, country, spreadsheet_status and currency.
--
--   WARNING: ALL THE DATA OF THESE TABLES IS LOST. Take a backup first.
--
-- Run the rollbacks of every later migration first (newest first). When another table still references one of
-- these tables (a table of the current "payment" schema, for example), the script lists the foreign keys and stops
-- without changing anything.
-- Safe to run more than once.
-- =====================================================================

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

DECLARE @tables TABLE (object_id INT PRIMARY KEY);
INSERT INTO @tables (object_id)
SELECT OBJECT_ID(N'dbo.' + t.name)
FROM (VALUES
    (N'spreadsheet_attachments'), (N'spreadsheet_history'), (N'spreadsheet_details'), (N'spreadsheet'),
    (N'app_user'), (N'client'), (N'country'), (N'spreadsheet_status'), (N'currency')
) AS t(name)
WHERE OBJECT_ID(N'dbo.' + t.name, N'U') IS NOT NULL;

IF EXISTS (SELECT 1 FROM sys.foreign_keys fk
           WHERE fk.referenced_object_id IN (SELECT object_id FROM @tables)
             AND fk.parent_object_id NOT IN (SELECT object_id FROM @tables))
BEGIN
    SELECT OBJECT_NAME(fk.parent_object_id) AS referencing_table,
           fk.name                          AS foreign_key,
           OBJECT_NAME(fk.referenced_object_id) AS referenced_table
    FROM sys.foreign_keys fk
    WHERE fk.referenced_object_id IN (SELECT object_id FROM @tables)
      AND fk.parent_object_id NOT IN (SELECT object_id FROM @tables)
    ORDER BY referencing_table;

    RAISERROR (N'Rollback 000 stopped: other tables still reference the tables of migration 000 (listed above). Roll back the later migrations first. Nothing was changed.', 16, 1);
    SET NOEXEC ON;   -- the rest of the script is not run
END;
GO

-- Children first, then the tables they reference.
IF OBJECT_ID(N'dbo.spreadsheet_attachments', N'U') IS NOT NULL DROP TABLE dbo.spreadsheet_attachments;
IF OBJECT_ID(N'dbo.spreadsheet_history', N'U') IS NOT NULL     DROP TABLE dbo.spreadsheet_history;
IF OBJECT_ID(N'dbo.spreadsheet_details', N'U') IS NOT NULL     DROP TABLE dbo.spreadsheet_details;
IF OBJECT_ID(N'dbo.spreadsheet', N'U') IS NOT NULL             DROP TABLE dbo.spreadsheet;
IF OBJECT_ID(N'dbo.app_user', N'U') IS NOT NULL                DROP TABLE dbo.app_user;
IF OBJECT_ID(N'dbo.client', N'U') IS NOT NULL                  DROP TABLE dbo.client;
IF OBJECT_ID(N'dbo.country', N'U') IS NOT NULL                 DROP TABLE dbo.country;
IF OBJECT_ID(N'dbo.spreadsheet_status', N'U') IS NOT NULL      DROP TABLE dbo.spreadsheet_status;
IF OBJECT_ID(N'dbo.currency', N'U') IS NOT NULL                DROP TABLE dbo.currency;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'000-init.sql';
GO

SET NOEXEC OFF;
GO
