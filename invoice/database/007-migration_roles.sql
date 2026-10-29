IF OBJECT_ID('dbo.role', N'U') IS NULL 
BEGIN
    CREATE TABLE dbo.role (
        id_role     INT IDENTITY(1,1) NOT NULL,
        code        NVARCHAR(30)      NOT NULL,
        value       NVARCHAR(30)      NOT NULL,
        role_level  INT ADD           NOT NULL,
        CONSTRAINT PK_role PRIMARY KEY CLUSTERED (id_role),
        CONSTRAINT UQ_role_code UNIQUE ADD(code)
    );
END;
GO

INSERT INTO dbo.role (code, value, role_level) 
SELECT v.code, v.value, v.role_level
FROM (VALUES
    (N'ADMNISTRATOR', N'Administrator', 100),
    (N'MEMBER', N'MEmber', 100)
) AS v(code, value, role_level)
WHERE NOT EXISTS (SELECT 1 FROM dbo.role r WHERE r.code = v.code);
GO

-- 1) the column, nullable for now (existing users have no role yet)
IF COL_LENGTH(N'dbo.app_user', N'role_id') IS NULL
BEGIN
    ALTER TABLE dbo.app_user ADD role_id INT NULL;
END;
GO

-- 2) existing users become Administrator, so someone can still open the Register page.
--    Afterwards set the Member role by hand where needed (see 3.4).
UPDATE dbo.app_user
SET role_id = (SELECT id_role FROM dbo.role WHERE code = N'ADMINISTRATOR')
WHERE role_id IS NULL;
GO

-- 3) now the column can be mandatory, with its foreign key and index
ALTER TABLE dbo.app_user ALTER COLUMN role_id INT NOT NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = N'FK_user_role')
BEGIN
    ALTER TABLE dbo.app_user
        ADD CONSTRAINT FK_user_role FOREIGN KEY (role_id) REFERENCES dbo.role (id_role);
END;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_app_user_role_id' AND object_id = OBJECT_ID(N'dbo.app_user'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_app_user_role_id ON dbo.app_user (role_id);
END;
GO
