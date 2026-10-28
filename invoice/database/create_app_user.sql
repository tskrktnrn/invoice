-- Create an application user for spreadsheet history records.
-- Replace @PasswordHash with a BCrypt or Argon2 hash.

DECLARE @Email NVARCHAR(255) = N'admin@example.com';
DECLARE @Name NVARCHAR(150) = N'Administrator';
DECLARE @PasswordHash NVARCHAR(255) = N'REPLACE_WITH_PASSWORD_HASH';

IF NOT EXISTS (
    SELECT 1
    FROM dbo.app_user
    WHERE email = @Email
)
BEGIN
    INSERT INTO dbo.app_user (email, name, password)
    VALUES (@Email, @Name, @PasswordHash);
END;
GO