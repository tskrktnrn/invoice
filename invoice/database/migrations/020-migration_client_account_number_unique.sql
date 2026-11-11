-- =====================================================================
-- 020 - Client account number unique: two clients never share an account number (client ID in the internal
--       system). It stays optional: the filtered index ignores the clients without one (NULL).
--   When account numbers are already shared, the script lists them and stops without changing anything:
--   change them in the client list, then run it again.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT account_number FROM dbo.client WHERE account_number IS NOT NULL
           GROUP BY account_number HAVING COUNT(*) > 1)
BEGIN
    SELECT account_number, COUNT(*) AS clients
    FROM dbo.client
    WHERE account_number IS NOT NULL
    GROUP BY account_number
    HAVING COUNT(*) > 1;
    THROW 50020, N'Account numbers shared by several clients (listed above): change them, then run this script again.', 1;
END
ELSE IF NOT EXISTS (SELECT 1 FROM sys.indexes
                    WHERE name = N'UQ_client_account_number' AND object_id = OBJECT_ID(N'dbo.client'))
    CREATE UNIQUE NONCLUSTERED INDEX UQ_client_account_number ON dbo.client (account_number)
        WHERE account_number IS NOT NULL;
GO
