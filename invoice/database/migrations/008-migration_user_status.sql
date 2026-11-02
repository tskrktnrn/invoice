-- =====================================================================
-- 008 - User status (Active / Inactive) and the history of the status of each user.
--
--   user_status  : ACTIVE (default for a new user) and INACTIVE.
--                  Only ACTIVE users can log in. The application relies on the codes.
--   app_user     : mandatory column user_status_id (foreign key).
--   user_history : one row per status change: the user concerned, the new status,
--                  who made the change (NULL = the system or a migration), a note and the date.
--
-- Safe to run more than once, and safe to run again after a failed attempt:
-- every step checks the current state first.
--
-- Existing users become ACTIVE and get a first history row.
-- =====================================================================

SET XACT_ABORT ON;
GO

-- 1. The status table --------------------------------------------------
IF OBJECT_ID(N'dbo.user_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.user_status (
        id_user_status INT IDENTITY(1,1) NOT NULL,
        code           NVARCHAR(30)      NOT NULL,
        value          NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_user_status PRIMARY KEY CLUSTERED (id_user_status),
        CONSTRAINT UQ_user_status_code UNIQUE (code)
    );
END;
GO

-- 2. The two statuses: Active first (it is the default) ----------------
INSERT INTO dbo.user_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'ACTIVE',   N'Active'),
    (N'INACTIVE', N'Inactive')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.user_status s WHERE s.code = v.code);
GO

-- 3. The column on app_user, nullable for now --------------------------
IF COL_LENGTH(N'dbo.app_user', N'user_status_id') IS NULL
BEGIN
    ALTER TABLE dbo.app_user ADD user_status_id INT NULL;
END;
GO

-- 4. Existing users are ACTIVE -----------------------------------------
UPDATE dbo.app_user
SET user_status_id = (SELECT id_user_status FROM dbo.user_status WHERE code = N'ACTIVE')
WHERE user_status_id IS NULL;
GO

-- 5. The column becomes mandatory --------------------------------------
-- SQL Server refuses ALTER COLUMN while an index uses the column: drop the index, alter, recreate it (step 7).
IF EXISTS (SELECT 1 FROM sys.indexes
           WHERE name = N'IX_app_user_user_status_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    DROP INDEX IX_app_user_user_status_id ON dbo.app_user;
END;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.app_user') AND name = N'user_status_id' AND is_nullable = 1)
BEGIN
    ALTER TABLE dbo.app_user ALTER COLUMN user_status_id INT NOT NULL;
END;
GO

-- 6. The foreign key ---------------------------------------------------
IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys
               WHERE name = N'FK_user_status' AND parent_object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    ALTER TABLE dbo.app_user
        ADD CONSTRAINT FK_user_status FOREIGN KEY (user_status_id) REFERENCES dbo.user_status (id_user_status);
END;
GO

-- 7. The index ---------------------------------------------------------
IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_app_user_user_status_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_app_user_user_status_id ON dbo.app_user (user_status_id);
END;
GO

-- 8. The history table -------------------------------------------------
IF OBJECT_ID(N'dbo.user_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.user_history (
        id_user_history INT IDENTITY(1,1) NOT NULL,
        user_id         INT               NOT NULL,   -- the user whose status changed
        user_status_id  INT               NOT NULL,   -- the status it received
        changed_by_id   INT               NULL,       -- who made the change (NULL = the system or a migration)
        note            NVARCHAR(MAX)     NULL,
        date_add        DATETIME2(0)      NOT NULL
            CONSTRAINT DF_user_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_user_history PRIMARY KEY CLUSTERED (id_user_history),
        CONSTRAINT FK_user_history_user
            FOREIGN KEY (user_id) REFERENCES dbo.app_user (id_user),
        CONSTRAINT FK_user_history_status
            FOREIGN KEY (user_status_id) REFERENCES dbo.user_status (id_user_status),
        CONSTRAINT FK_user_history_changed_by
            FOREIGN KEY (changed_by_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_user_history_user_id       ON dbo.user_history (user_id, date_add);
    CREATE NONCLUSTERED INDEX IX_user_history_status_id     ON dbo.user_history (user_status_id);
    CREATE NONCLUSTERED INDEX IX_user_history_changed_by_id ON dbo.user_history (changed_by_id)
        WHERE changed_by_id IS NOT NULL;
END;
GO

-- 9. A first history row for every user that has none ------------------
INSERT INTO dbo.user_history (user_id, user_status_id, changed_by_id, note)
SELECT u.id_user, u.user_status_id, NULL, N'Status set by the migration'
FROM dbo.app_user u
WHERE NOT EXISTS (SELECT 1 FROM dbo.user_history h WHERE h.user_id = u.id_user);
GO

-- 10. Check ------------------------------------------------------------
SELECT id_user_status, code, value FROM dbo.user_status ORDER BY id_user_status;

SELECT u.email, s.code AS status, (SELECT COUNT(*) FROM dbo.user_history h WHERE h.user_id = u.id_user) AS history_rows
FROM dbo.app_user u
JOIN dbo.user_status s ON s.id_user_status = u.user_status_id
ORDER BY u.id_user;
GO
