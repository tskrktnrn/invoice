-- =====================================================================
-- 021 - Payment description required: dbo.payment.description becomes NOT NULL.
--   Every payment has a description: typed in the form, or given by the bank statement (HSBC Narrative,
--   standard "DESCRIPTION - REFERENCE"); the application refuses a payment or an imported row without one.
--   When payments have no description yet, the script lists them and stops without changing anything:
--   give them a description (Edit payment), then run it again.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF EXISTS (SELECT 1 FROM dbo.payment WHERE description IS NULL OR LTRIM(RTRIM(description)) = N'')
BEGIN
    SELECT id_payment, date_payment, received_amount, client_id
    FROM dbo.payment
    WHERE description IS NULL OR LTRIM(RTRIM(description)) = N''
    ORDER BY date_payment;
    THROW 50021, N'Payments without description (listed above): give them one, then run this script again.', 1;
END
ELSE IF EXISTS (SELECT 1 FROM sys.columns
                WHERE object_id = OBJECT_ID(N'dbo.payment') AND name = N'description' AND is_nullable = 1)
    ALTER TABLE dbo.payment ALTER COLUMN description NVARCHAR(500) NOT NULL;
GO
