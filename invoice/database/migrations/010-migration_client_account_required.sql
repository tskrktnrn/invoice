-- =====================================================================
-- 010 - The account number of a client becomes required (NOT NULL).
--
-- The payment list shows the account number of the client instead of its name,
-- and the client list can be searched by account number.
--
-- Clients created before this script may have no account number. The script does NOT invent one:
-- it lists those clients and stops, so that the real account numbers are entered first
-- (Clients > Edit in the application, or an UPDATE), then the script is run again.
--
-- Safe to run more than once: nothing happens when the column is already NOT NULL.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'account_number' AND is_nullable = 1)
BEGIN
    IF EXISTS (SELECT 1 FROM dbo.client WHERE account_number IS NULL OR LTRIM(RTRIM(account_number)) = N'')
    BEGIN
        -- The clients to complete.
        SELECT id_client, name
        FROM dbo.client
        WHERE account_number IS NULL OR LTRIM(RTRIM(account_number)) = N''
        ORDER BY name;

        THROW 50010, N'Some clients have no account number (listed above). Enter them, then run this script again. Nothing was changed.', 1;
    END;

    ALTER TABLE dbo.client ALTER COLUMN account_number NVARCHAR(100) NOT NULL;
END;
GO
