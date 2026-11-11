-- =====================================================================
-- 019 - Index on payment.date_payment: the dashboard and the date filter of the payment list
--   select the payments of a period.
-- Safe to run more than once.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_payment_date_payment' AND object_id = OBJECT_ID(N'dbo.payment'))
    CREATE NONCLUSTERED INDEX IX_payment_date_payment ON dbo.payment (date_payment);
GO
