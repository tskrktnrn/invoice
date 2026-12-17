-- =====================================================================
-- 024 - No more payment attachments:
--   * the application no longer saves, stores nor shows any file of a payment (bank documents): the table
--     dbo.payment_attachments, its index and its foreign key are dropped;
--   * the files it pointed to are not touched: delete the old upload folder by hand if it is no longer needed.
-- Run it as an administrator of the database, before starting the new version of the application.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

IF OBJECT_ID(N'dbo.payment_attachments', N'U') IS NOT NULL
    DROP TABLE dbo.payment_attachments;   -- drops its index and its foreign key too
GO
