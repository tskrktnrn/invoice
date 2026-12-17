-- =====================================================================
-- Rollback of 012 - Every payment needs a client again: payment.client_id becomes NOT NULL.
--   SQL Server refuses to change a column that an index depends on: IX_payment_client_id is dropped, the column
--   changed and the index created again, in one transaction.
--
-- When payments have no client (imported, not assigned yet), the script lists them and stops without changing
-- anything: assign them a client, or delete them, then run it again.
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.payment') AND name = N'client_id' AND is_nullable = 1)
BEGIN
    IF EXISTS (SELECT 1 FROM dbo.payment WHERE client_id IS NULL)
    BEGIN
        SELECT id_payment, description
        FROM dbo.payment
        WHERE client_id IS NULL
        ORDER BY id_payment;

        THROW 51012, N'Rollback 012 stopped: some payments have no client (listed above). Assign them one or delete them, then run this script again. Nothing was changed.', 1;
    END;

    BEGIN TRANSACTION;

    IF EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_payment_client_id' AND object_id = OBJECT_ID(N'dbo.payment'))
        DROP INDEX IX_payment_client_id ON dbo.payment;

    ALTER TABLE dbo.payment ALTER COLUMN client_id INT NOT NULL;

    CREATE NONCLUSTERED INDEX IX_payment_client_id ON dbo.payment (client_id);

    COMMIT TRANSACTION;
END;

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'012-migration_allow_unassigned_payment_client.sql';
GO
