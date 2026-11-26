-- =====================================================================
-- dev-only/data-dev-admin.sql - DEVELOPMENT ONLY. Never run it on a PC of a user or in production.
-- Creates a test administrator (run after staging/data.sql). Ask the team for its password.
-- On a real installation the first administrator is created by the application at its first start
-- (FirstAdminInitializer, from the email and password given to setup-database.ps1).
-- =====================================================================

USE [db_invoice];
GO

-- The first administrator: ACTIVE, with the first row of its history.
INSERT INTO dbo.app_user (email, name, password, role_id, user_status_id)
SELECT N'admin@dataminesoftware.com', N'admin',
       N'$2a$10$YJyOE4l4ip2GJkL6GXmvTOL8mykSHOQJtJMyhRPLm6BKe/iuyg2E2',
       r.id_role,
       s.id_user_status
FROM dbo.role r
CROSS JOIN dbo.user_status s
WHERE r.code = N'ADMINISTRATOR'
  AND s.code = N'ACTIVE'
  AND NOT EXISTS (SELECT 1 FROM dbo.app_user u WHERE u.email = N'admin@dataminesoftware.com');
GO

INSERT INTO dbo.user_history (user_id, user_status_id, changed_by_id, note)
SELECT u.id_user, u.user_status_id, NULL, N'First account of the database'
FROM dbo.app_user u
WHERE NOT EXISTS (SELECT 1 FROM dbo.user_history h WHERE h.user_id = u.id_user);
GO
