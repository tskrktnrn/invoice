-- =====================================================================
-- data.sql - reference data of the Invoice Manager (run it after table.sql)
--   currencies, statuses (payment, GP invoice, user), countries and roles.
--   No user: the first administrator is created by the application, see FirstAdminInitializer. No client: they are entered in the application.
-- Safe to run again: a row that already exists is never inserted twice.
-- =====================================================================

USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- ---------------------------------------------------------------------
-- 1. Reference data
-- ---------------------------------------------------------------------

-- Currencies: USD first (required, every invoice is in USD), ZAR second.
INSERT INTO dbo.currency (code, value)
SELECT v.code, v.value
FROM (VALUES (N'USD', N'US Dollar')) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.currency c WHERE c.code = v.code);
GO

INSERT INTO dbo.currency (code, value)
SELECT v.code, v.value
FROM (VALUES (N'ZAR', N'South African Rand')) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.currency c WHERE c.code = v.code);
GO

-- Statuses of a payment (computed by the application, never typed by hand).
INSERT INTO dbo.payment_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'NOT MATCHED', N'Not matched'),
    (N'PENDING GP VALIDATION', N'Pending GP validation'),
    (N'PARTIAL',     N'Partial'),
    (N'NOT RESOLVED',     N'Not resolved'),
    (N'COMPLETED',   N'Completed')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.payment_status s WHERE s.code = v.code);
GO

-- Statuses of a GP invoice: every new GP invoice is PENDING VALIDATION; only an administrator validates it.
-- Do not change the codes: the application relies on them.
INSERT INTO dbo.gp_invoice_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'PENDING VALIDATION', N'Pending validation'),
    (N'VALIDATED',          N'Validated')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.gp_invoice_status s WHERE s.code = v.code);
GO

-- Countries of the world: the 193 UN member states, the Holy See, Palestine, Kosovo and Taiwan.
INSERT INTO dbo.country (name)
SELECT v.name
FROM (VALUES
    (N'Afghanistan'), (N'Albania'), (N'Algeria'), (N'Andorra'), (N'Angola'),
    (N'Antigua and Barbuda'), (N'Argentina'), (N'Armenia'), (N'Australia'), (N'Austria'),
    (N'Azerbaijan'), (N'Bahamas'), (N'Bahrain'), (N'Bangladesh'), (N'Barbados'),
    (N'Belarus'), (N'Belgium'), (N'Belize'), (N'Benin'), (N'Bhutan'),
    (N'Bolivia'), (N'Bosnia and Herzegovina'), (N'Botswana'), (N'Brazil'), (N'Brunei'),
    (N'Bulgaria'), (N'Burkina Faso'), (N'Burundi'), (N'Cabo Verde'), (N'Cambodia'),
    (N'Cameroon'), (N'Canada'), (N'Central African Republic'), (N'Chad'), (N'Chile'),
    (N'China'), (N'Colombia'), (N'Comoros'), (N'Congo'), (N'Costa Rica'),
    (N'Cote d''Ivoire'), (N'Croatia'), (N'Cuba'), (N'Cyprus'), (N'Czechia'),
    (N'Democratic Republic of the Congo'), (N'Denmark'), (N'Djibouti'), (N'Dominica'), (N'Dominican Republic'),
    (N'Ecuador'), (N'Egypt'), (N'El Salvador'), (N'Equatorial Guinea'), (N'Eritrea'),
    (N'Estonia'), (N'Eswatini'), (N'Ethiopia'), (N'Fiji'), (N'Finland'),
    (N'France'), (N'Gabon'), (N'Gambia'), (N'Georgia'), (N'Germany'),
    (N'Ghana'), (N'Greece'), (N'Grenada'), (N'Guatemala'), (N'Guinea'),
    (N'Guinea-Bissau'), (N'Guyana'), (N'Haiti'), (N'Holy See'), (N'Honduras'),
    (N'Hungary'), (N'Iceland'), (N'India'), (N'Indonesia'), (N'Iran'),
    (N'Iraq'), (N'Ireland'), (N'Israel'), (N'Italy'), (N'Jamaica'),
    (N'Japan'), (N'Jordan'), (N'Kazakhstan'), (N'Kenya'), (N'Kiribati'),
    (N'Kosovo'), (N'Kuwait'), (N'Kyrgyzstan'), (N'Laos'), (N'Latvia'),
    (N'Lebanon'), (N'Lesotho'), (N'Liberia'), (N'Libya'), (N'Liechtenstein'),
    (N'Lithuania'), (N'Luxembourg'), (N'Madagascar'), (N'Malawi'), (N'Malaysia'),
    (N'Maldives'), (N'Mali'), (N'Malta'), (N'Marshall Islands'), (N'Mauritania'),
    (N'Mauritius'), (N'Mexico'), (N'Micronesia'), (N'Moldova'), (N'Monaco'),
    (N'Mongolia'), (N'Montenegro'), (N'Morocco'), (N'Mozambique'), (N'Myanmar'),
    (N'Namibia'), (N'Nauru'), (N'Nepal'), (N'Netherlands'), (N'New Zealand'),
    (N'Nicaragua'), (N'Niger'), (N'Nigeria'), (N'North Korea'), (N'North Macedonia'),
    (N'Norway'), (N'Oman'), (N'Pakistan'), (N'Palau'), (N'Palestine'),
    (N'Panama'), (N'Papua New Guinea'), (N'Paraguay'), (N'Peru'), (N'Philippines'),
    (N'Poland'), (N'Portugal'), (N'Qatar'), (N'Romania'), (N'Russia'),
    (N'Rwanda'), (N'Saint Kitts and Nevis'), (N'Saint Lucia'), (N'Saint Vincent and the Grenadines'), (N'Samoa'),
    (N'San Marino'), (N'Sao Tome and Principe'), (N'Saudi Arabia'), (N'Senegal'), (N'Serbia'),
    (N'Seychelles'), (N'Sierra Leone'), (N'Singapore'), (N'Slovakia'), (N'Slovenia'),
    (N'Solomon Islands'), (N'Somalia'), (N'South Africa'), (N'South Korea'), (N'South Sudan'),
    (N'Spain'), (N'Sri Lanka'), (N'Sudan'), (N'Suriname'), (N'Sweden'),
    (N'Switzerland'), (N'Syria'), (N'Taiwan'), (N'Tajikistan'), (N'Tanzania'),
    (N'Thailand'), (N'Timor-Leste'), (N'Togo'), (N'Tonga'), (N'Trinidad and Tobago'),
    (N'Tunisia'), (N'Turkiye'), (N'Turkmenistan'), (N'Tuvalu'), (N'Uganda'),
    (N'Ukraine'), (N'United Arab Emirates'), (N'United Kingdom'), (N'United States'), (N'Uruguay'),
    (N'Uzbekistan'), (N'Vanuatu'), (N'Venezuela'), (N'Vietnam'), (N'Yemen'),
    (N'Zambia'), (N'Zimbabwe')
) AS v(name)
WHERE NOT EXISTS (SELECT 1 FROM dbo.country c WHERE c.name = v.name);
GO

-- Roles: Administrator (100) and Member (10). Do not change the codes: the application relies on them.
INSERT INTO dbo.role (code, value, role_level)
SELECT v.code, v.value, v.role_level
FROM (VALUES
    (N'ADMINISTRATOR', N'Administrator', 100),
    (N'MEMBER',        N'Member',         10)
) AS v(code, value, role_level)
WHERE NOT EXISTS (SELECT 1 FROM dbo.role r WHERE r.code = v.code);
GO

-- User statuses: Active (the default of a new user) and Inactive. Only ACTIVE users can log in.
-- Do not change the codes: the application relies on them.
INSERT INTO dbo.user_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'ACTIVE',   N'Active'),
    (N'INACTIVE', N'Inactive')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.user_status s WHERE s.code = v.code);
GO

-- ---------------------------------------------------------------------
-- 2. First administrator
-- ---------------------------------------------------------------------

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

