-- Add the creation timestamp to an existing spreadsheet table.
-- SQL Server migration: safe to run more than once.

IF COL_LENGTH('dbo.spreadsheet', 'date_add') IS NULL
BEGIN
    ALTER TABLE dbo.spreadsheet
        ADD date_add DATETIME2(0) NOT NULL
            CONSTRAINT DF_spreadsheet_date_add DEFAULT (SYSDATETIME()) WITH VALUES;
END;
GO