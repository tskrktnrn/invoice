-- Add billing information to existing clients.

IF COL_LENGTH('dbo.client', 'billing_address') IS NULL
BEGIN
    ALTER TABLE dbo.client
        ADD billing_address NVARCHAR(500) NULL;
END;
GO

IF COL_LENGTH('dbo.client', 'account_number') IS NULL
BEGIN
    ALTER TABLE dbo.client
        ADD account_number NVARCHAR(100) NULL;
END;
GO