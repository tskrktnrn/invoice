-- =====================================================================
-- 009 - Audit log: one row per audited action (login, logout, create, update, delete, view).
--
-- Times are stored in UTC (default SYSUTCDATETIME()).
--
-- Safe to run more than once: the table and each index are created only when missing.
-- =====================================================================

SET XACT_ABORT ON;
GO

IF OBJECT_ID(N'dbo.audit_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.audit_log (
        id_audit_log BIGINT IDENTITY(1,1) NOT NULL,
        user_id INT NULL,
        username NVARCHAR(255) NULL,
        action NVARCHAR(40) NOT NULL,
        entity_name NVARCHAR(100) NULL,
        entity_id NVARCHAR(100) NULL,
        description NVARCHAR(1000) NOT NULL,
        old_values NVARCHAR(MAX) NULL,
        new_values NVARCHAR(MAX) NULL,
        ip_address NVARCHAR(100) NULL,
        user_agent NVARCHAR(1000) NULL,
        event_timestamp DATETIME2(3) NOT NULL CONSTRAINT DF_audit_log_timestamp DEFAULT SYSUTCDATETIME(),
        status NVARCHAR(20) NOT NULL,
        additional_data NVARCHAR(MAX) NULL,
        CONSTRAINT PK_audit_log PRIMARY KEY CLUSTERED (id_audit_log),
        CONSTRAINT FK_audit_log_user FOREIGN KEY (user_id) REFERENCES dbo.app_user(id_user),
        CONSTRAINT CK_audit_log_status CHECK (status IN ('SUCCESS', 'FAILURE'))
    );
END;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_log_timestamp' AND object_id = OBJECT_ID(N'dbo.audit_log'))
    CREATE NONCLUSTERED INDEX IX_audit_log_timestamp ON dbo.audit_log(event_timestamp DESC);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_log_user_id' AND object_id = OBJECT_ID(N'dbo.audit_log'))
    CREATE NONCLUSTERED INDEX IX_audit_log_user_id ON dbo.audit_log(user_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_log_action' AND object_id = OBJECT_ID(N'dbo.audit_log'))
    CREATE NONCLUSTERED INDEX IX_audit_log_action ON dbo.audit_log(action);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_log_entity' AND object_id = OBJECT_ID(N'dbo.audit_log'))
    CREATE NONCLUSTERED INDEX IX_audit_log_entity ON dbo.audit_log(entity_name);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_log_status' AND object_id = OBJECT_ID(N'dbo.audit_log'))
    CREATE NONCLUSTERED INDEX IX_audit_log_status ON dbo.audit_log(status);
GO
