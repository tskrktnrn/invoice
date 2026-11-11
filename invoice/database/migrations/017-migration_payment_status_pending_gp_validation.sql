-- =====================================================================
-- 017 - New payment status PENDING GP VALIDATION: a payment linked to at least one GP invoice that is not
--       validated yet. It wins over the comparison of the amounts (Partial, Completed, Not resolved).
--       The status of a payment is computed by the application; this script only adds the row.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

INSERT INTO dbo.payment_status (code, value)
SELECT N'PENDING GP VALIDATION', N'Pending GP validation'
WHERE NOT EXISTS (SELECT 1 FROM dbo.payment_status WHERE code = N'PENDING GP VALIDATION');
GO
