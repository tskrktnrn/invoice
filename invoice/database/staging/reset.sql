-- =====================================================================
-- reset.sql - deletes every payment, client and GP invoice, and everything that hangs from them
--
-- Deleted (children first, because of the foreign keys):
--   payment_history            -> status changes and notes
--   payment_attachments        -> rows only: the uploaded files stay in the upload folder (deleting a payment in
--                                 the application deletes its files too)
--   payment_details            -> GP invoice lines
--   payment                    -> the payments themselves
--   client                     -> the clients (used by the payments only)
--   gp_invoice_status_history  -> status changes of the GP invoices
--   gp_invoice                 -> the GP invoices
--
-- NOT touched: country, currency, payment_status, role, user_status, app_user, user_history, gp_invoice_status.
--
-- Everything runs in one transaction: either all rows are deleted or none.
-- Run it only on a development database: the deletion cannot be undone.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

BEGIN TRANSACTION;

    DELETE FROM dbo.payment_history;
    DELETE FROM dbo.payment_attachments;
    DELETE FROM dbo.payment_details;
    DELETE FROM dbo.payment;
    DELETE FROM dbo.client;
    DELETE FROM dbo.gp_invoice_status_history;
    DELETE FROM dbo.gp_invoice;

COMMIT TRANSACTION;
GO

-- Optional: make the next ids start at 1 again (uncomment to use).
-- DBCC CHECKIDENT ('dbo.payment_history',     RESEED, 0);
-- DBCC CHECKIDENT ('dbo.payment_attachments', RESEED, 0);
-- DBCC CHECKIDENT ('dbo.payment_details',     RESEED, 0);
-- DBCC CHECKIDENT ('dbo.payment',             RESEED, 0);
-- DBCC CHECKIDENT ('dbo.client',              RESEED, 0);
-- DBCC CHECKIDENT ('dbo.gp_invoice_status_history', RESEED, 0);
-- DBCC CHECKIDENT ('dbo.gp_invoice',          RESEED, 0);
-- GO

-- Check: every count must be 0.
SELECT 'payment_history' AS [table], COUNT(*) AS [rows] FROM dbo.payment_history
UNION ALL SELECT 'payment_attachments', COUNT(*) FROM dbo.payment_attachments
UNION ALL SELECT 'payment_details',     COUNT(*) FROM dbo.payment_details
UNION ALL SELECT 'payment',             COUNT(*) FROM dbo.payment
UNION ALL SELECT 'client',              COUNT(*) FROM dbo.client
UNION ALL SELECT 'gp_invoice_status_history', COUNT(*) FROM dbo.gp_invoice_status_history
UNION ALL SELECT 'gp_invoice',          COUNT(*) FROM dbo.gp_invoice;
GO
