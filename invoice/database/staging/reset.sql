-- =====================================================================
-- reset.sql - deletes every spreadsheet and everything that hangs from it
--
-- Deleted (children first, because of the foreign keys):
--   spreadsheet_history      -> status changes and notes
--   spreadsheet_attachments  -> rows only: the uploaded files stay in the upload folder
--   spreadsheet_details      -> GP invoice lines
--   spreadsheet              -> the spreadsheets themselves
--
-- NOT touched: client, country, currency, spreadsheet_status, role, user_status, app_user, user_history.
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

    DELETE FROM dbo.spreadsheet_history;
    DELETE FROM dbo.spreadsheet_attachments;
    DELETE FROM dbo.spreadsheet_details;
    DELETE FROM dbo.spreadsheet;

COMMIT TRANSACTION;
GO

-- Optional: make the next ids start at 1 again (uncomment to use).
-- DBCC CHECKIDENT ('dbo.spreadsheet_history',     RESEED, 0);
-- DBCC CHECKIDENT ('dbo.spreadsheet_attachments', RESEED, 0);
-- DBCC CHECKIDENT ('dbo.spreadsheet_details',     RESEED, 0);
-- DBCC CHECKIDENT ('dbo.spreadsheet',             RESEED, 0);
-- GO

-- Check: all four counts must be 0.
SELECT 'spreadsheet_history' AS [table], COUNT(*) AS [rows] FROM dbo.spreadsheet_history
UNION ALL SELECT 'spreadsheet_attachments', COUNT(*) FROM dbo.spreadsheet_attachments
UNION ALL SELECT 'spreadsheet_details',     COUNT(*) FROM dbo.spreadsheet_details
UNION ALL SELECT 'spreadsheet',             COUNT(*) FROM dbo.spreadsheet;
GO
