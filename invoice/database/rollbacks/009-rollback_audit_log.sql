-- =====================================================================
-- Rollback of 009 - Drops the audit_log table (its indexes go with it).
--
--   WARNING: the whole audit log is lost. Export it first if it must be kept.
--
-- Run the rollbacks of every later migration first (newest first).
-- Safe to run more than once.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF OBJECT_ID(N'dbo.audit_log', N'U') IS NOT NULL
BEGIN
    DROP TABLE dbo.audit_log;
END;
GO

-- The migration is no longer recorded as applied.
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NOT NULL
    DELETE FROM dbo.schema_migration WHERE file_name = N'009-migration_audit_log.sql';
GO
