-- =====================================================================
-- 011 - The account number of a client becomes optional again (NULL allowed), and the demo clients
--       of table.sql follow the new meaning of the columns:
--         name           = customer reference   (ACC-1001 ...)
--         account_number = client number in the internal system (CID001 ...)
--
-- Only the ten demo clients are renamed (found by their former demo name); other clients are not touched.
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.client') AND name = N'account_number' AND is_nullable = 0)
BEGIN
    ALTER TABLE dbo.client ALTER COLUMN account_number NVARCHAR(100) NULL;
END;
GO

UPDATE c
SET c.name = v.new_name,
    c.account_number = v.new_account_number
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
) AS v(old_name, new_name, new_account_number) ON c.name = v.old_name;
GO
