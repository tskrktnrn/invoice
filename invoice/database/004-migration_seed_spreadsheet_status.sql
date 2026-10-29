-- Seed the statuses required when creating a spreadsheet.
-- SQL Server migration: safe to run more than once.

IF NOT EXISTS (SELECT 1 FROM dbo.spreadsheet_status WHERE code = 'NOT MATCHED')
BEGIN
    INSERT INTO dbo.spreadsheet_status (code, value)
    VALUES ('NOT MATCHED', 'Not matched');
END;

IF NOT EXISTS (SELECT 1 FROM dbo.spreadsheet_status WHERE code = 'PARTIAL')
BEGIN
    INSERT INTO dbo.spreadsheet_status (code, value)
    VALUES ('PARTIAL', 'Partial');
END;

IF NOT EXISTS (SELECT 1 FROM dbo.spreadsheet_status WHERE code = 'COMPLETED')
BEGIN
    INSERT INTO dbo.spreadsheet_status (code, value)
    VALUES ('COMPLETED', 'Completed');
END;
GO