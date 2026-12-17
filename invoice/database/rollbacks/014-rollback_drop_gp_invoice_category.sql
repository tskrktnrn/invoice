-- =====================================================================
-- Rollback of 014 - GP invoice categories.
--   Migration 014 drops gp_invoice_category and gp_invoice.gp_invoice_category_id, which only an early version of
--   migration 013 created. That version was never committed: the definition of the category table (its columns,
--   its reference data) is not in this repository, so this rollback cannot create them again.
--
--   It changes no table: it only removes the record of migration 014. On a database built from the committed
--   migration 013, 014 had nothing to do, so the schema already is the one before 014.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

PRINT N'Rollback 014: the GP invoice categories cannot be created again (their definition is not known). No table was changed.';

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'014-migration_drop_gp_invoice_category.sql';
GO
