-- Seed the USD currency required for invoice creation.

IF NOT EXISTS (SELECT 1 FROM dbo.currency WHERE code = 'USD')
BEGIN
    INSERT INTO dbo.currency (code, value)
    VALUES ('USD', 'US Dollar');
END;
GO