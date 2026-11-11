-- =====================================================================
-- 014 - GP invoices no longer have a category.
--   For a database where an earlier version of migration 013 created gp_invoice_category and
--   gp_invoice.gp_invoice_category_id: both are removed. Nothing to do on any other database.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

IF OBJECT_ID(N'dbo.FK_gp_invoice_category', N'F') IS NOT NULL
    ALTER TABLE dbo.gp_invoice DROP CONSTRAINT FK_gp_invoice_category;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_gp_invoice_category_id'
           AND object_id = OBJECT_ID(N'dbo.gp_invoice'))
    DROP INDEX IX_gp_invoice_category_id ON dbo.gp_invoice;
GO

IF COL_LENGTH(N'dbo.gp_invoice', N'gp_invoice_category_id') IS NOT NULL
    ALTER TABLE dbo.gp_invoice DROP COLUMN gp_invoice_category_id;
GO

IF OBJECT_ID(N'dbo.gp_invoice_category', N'U') IS NOT NULL
    DROP TABLE dbo.gp_invoice_category;
GO
