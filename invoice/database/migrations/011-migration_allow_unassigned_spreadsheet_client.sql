-- Imported payments may remain unassigned until a client is selected.

ALTER TABLE dbo.spreadsheet
    ALTER COLUMN client_id INT NULL;
GO
