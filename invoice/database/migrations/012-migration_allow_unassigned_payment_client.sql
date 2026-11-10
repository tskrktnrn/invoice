-- Imported payments may remain unassigned until a client is selected.
-- (From the import feature. For a database already created with table.sql before this change.)

ALTER TABLE dbo.payment
    ALTER COLUMN client_id INT NULL;
GO
