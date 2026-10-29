-- A GP invoice id belongs to ONE spreadsheet only, and a spreadsheet whose GP invoices exceed
-- its received amount is NOT RESOLVED.
--
-- For a database created BEFORE this rule (table.sql already contains it):
--   1. makes sure the NOT RESOLVED status exists;
--   2. replaces the plain index on gp_id by a UNIQUE one.
--
-- Safe to run more than once. Step 2 FAILS (and changes nothing) if two spreadsheets already share
-- a GP id: delete the data first (reset.sql on a development database) or fix those rows.

SET XACT_ABORT ON;
GO

IF NOT EXISTS (SELECT 1 FROM dbo.spreadsheet_status WHERE code = N'NOT RESOLVED')
BEGIN
    INSERT INTO dbo.spreadsheet_status (code, value)
    VALUES (N'NOT RESOLVED', N'Not resolved');
END;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_spreadsheet_details_gp_id'
      AND object_id = OBJECT_ID(N'dbo.spreadsheet_details')
)
BEGIN
    BEGIN TRANSACTION;

        IF EXISTS (
            SELECT 1 FROM sys.indexes
            WHERE name = N'IX_spreadsheet_details_gp_id'
              AND object_id = OBJECT_ID(N'dbo.spreadsheet_details')
        )
        BEGIN
            DROP INDEX IX_spreadsheet_details_gp_id ON dbo.spreadsheet_details;
        END;

        CREATE UNIQUE NONCLUSTERED INDEX UX_spreadsheet_details_gp_id
            ON dbo.spreadsheet_details (gp_id)
            WHERE gp_id IS NOT NULL;

    COMMIT TRANSACTION;
END;
GO
