-- =====================================================================
-- Rollback of 011 - Back to the state left by 010:
--   * the account number of a client is required again (NOT NULL);
--   * the ten demo clients get their former names back (ACC-1001 -> Aurora Trading Ltd ...). They are found by their
--     name AND their account number (ACC-1001 + CID001 ...), so a real client is never renamed. Their account
--     number stays CID001 ...: the values it had before 011 are not known.
--
-- When clients have no account number, the script lists them and stops without changing anything: enter them
-- (Clients > Edit, or an UPDATE), then run it again.
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM dbo.client WHERE account_number IS NULL OR LTRIM(RTRIM(account_number)) = N'')
BEGIN
    -- The clients to complete.
    SELECT id_client, name
    FROM dbo.client
    WHERE account_number IS NULL OR LTRIM(RTRIM(account_number)) = N''
    ORDER BY name;

    THROW 51011, N'Rollback 011 stopped: some clients have no account number (listed above), and before 011 it was required. Enter them, then run this script again. Nothing was changed.', 1;
END;

BEGIN TRANSACTION;

UPDATE c
SET c.name = v.old_name
FROM dbo.client c
JOIN (VALUES
    (N'Aurora Trading Ltd',     N'ACC-1001', N'CID001'),
    (N'Baobab Logistics SARL',  N'ACC-1002', N'CID002'),
    (N'Cedar Peak Holdings',    N'ACC-1003', N'CID003'),
    (N'Delta Harbour Shipping', N'ACC-1004', N'CID004'),
    (N'Ember Software GmbH',    N'ACC-1005', N'CID005'),
    (N'Fjord Analytics AS',     N'ACC-1006', N'CID006'),
    (N'Granite Ridge Mining',   N'ACC-1007', N'CID007'),
    (N'Horizon Retail SAS',     N'ACC-1008', N'CID008'),
    (N'Indigo Energy Ltd',      N'ACC-1009', N'CID009'),
    (N'Jade Lotus Imports',     N'ACC-1010', N'CID010')
) AS v(old_name, new_name, account_number) ON c.name = v.new_name AND c.account_number = v.account_number;

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'account_number' AND is_nullable = 1)
BEGIN
    ALTER TABLE dbo.client ALTER COLUMN account_number NVARCHAR(100) NOT NULL;
END;

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'011-migration_client_account_optional.sql';

COMMIT TRANSACTION;
GO
