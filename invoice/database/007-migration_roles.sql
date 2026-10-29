-- =====================================================================
-- 007 - Roles: a role table and a mandatory foreign key from app_user.
--
--   role.role_level : the higher the number, the more privileges
--                     (Administrator 100, Member 10).
--   The application authorises by CODE (ADMINISTRATOR, MEMBER): do not change the codes.
--
-- Safe to run more than once, and safe to run again after a failed attempt:
-- every step checks the current state first.
--
-- Existing users all become ADMINISTRATOR, so someone can still open the Register page.
-- Set the Member role by hand afterwards where needed:
--     UPDATE u SET u.role_id = r.id_role
--     FROM dbo.app_user u JOIN dbo.role r ON r.code = N'MEMBER'
--     WHERE u.email = N'someone@example.com';
-- =====================================================================

SET XACT_ABORT ON;
GO

-- 1. The role table ----------------------------------------------------
IF OBJECT_ID(N'dbo.role', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.role (
        id_role    INT IDENTITY(1,1) NOT NULL,
        code       NVARCHAR(30)      NOT NULL,
        value      NVARCHAR(100)     NOT NULL,
        role_level INT               NOT NULL,
        CONSTRAINT PK_role PRIMARY KEY CLUSTERED (id_role),
        CONSTRAINT UQ_role_code UNIQUE (code)
    );
END;
GO

-- 2. The two roles -----------------------------------------------------
-- Repairs the misspelt code of a previous attempt, if it was ever inserted.
UPDATE dbo.role SET code = N'ADMINISTRATOR' WHERE code = N'ADMNISTRATOR';
GO

INSERT INTO dbo.role (code, value, role_level)
SELECT v.code, v.value, v.role_level
FROM (VALUES
    (N'ADMINISTRATOR', N'Administrator', 100),
    (N'MEMBER',        N'Member',         10)
) AS v(code, value, role_level)
WHERE NOT EXISTS (SELECT 1 FROM dbo.role r WHERE r.code = v.code);
GO

-- Makes the label and the level match the definition above, whatever a previous run left.
UPDATE r
SET r.value = v.value,
    r.role_level = v.role_level
FROM dbo.role r
JOIN (VALUES
    (N'ADMINISTRATOR', N'Administrator', 100),
    (N'MEMBER',        N'Member',         10)
) AS v(code, value, role_level) ON v.code = r.code;
GO

-- 3. The column on app_user, nullable for now --------------------------
IF COL_LENGTH(N'dbo.app_user', N'role_id') IS NULL
BEGIN
    ALTER TABLE dbo.app_user ADD role_id INT NULL;
END;
GO

-- 4. Existing users get a role (Administrator) -------------------------
UPDATE dbo.app_user
SET role_id = (SELECT id_role FROM dbo.role WHERE code = N'ADMINISTRATOR')
WHERE role_id IS NULL;
GO

-- 5. The column becomes mandatory --------------------------------------
-- SQL Server refuses ALTER COLUMN while an index uses the column: drop the index, alter, recreate it (step 7).
IF EXISTS (SELECT 1 FROM sys.indexes
           WHERE name = N'IX_app_user_role_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    DROP INDEX IX_app_user_role_id ON dbo.app_user;
END;
GO

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID(N'dbo.app_user') AND name = N'role_id' AND is_nullable = 1)
BEGIN
    ALTER TABLE dbo.app_user ALTER COLUMN role_id INT NOT NULL;
END;
GO

-- 6. The foreign key ---------------------------------------------------
IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys
               WHERE name = N'FK_user_role' AND parent_object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    ALTER TABLE dbo.app_user
        ADD CONSTRAINT FK_user_role FOREIGN KEY (role_id) REFERENCES dbo.role (id_role);
END;
GO

-- 7. The index ---------------------------------------------------------
IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_app_user_role_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_app_user_role_id ON dbo.app_user (role_id);
END;
GO

-- 8. Check -------------------------------------------------------------
SELECT id_role, code, value, role_level FROM dbo.role ORDER BY role_level DESC;

SELECT u.email, u.name, r.code AS role
FROM dbo.app_user u
JOIN dbo.role r ON r.id_role = u.role_id
ORDER BY u.id_user;
GO
