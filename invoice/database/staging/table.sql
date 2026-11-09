USE [db_invoice];
GO

SET NOCOUNT ON;
SET XACT_ABORT ON;
GO

-- ---------------------------------------------------------------------
-- 1. Reference tables
-- ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.currency', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.currency (
        id_currency INT IDENTITY(1,1) NOT NULL,
        code        NVARCHAR(10)      NOT NULL,
        value       NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_currency PRIMARY KEY CLUSTERED (id_currency),
        CONSTRAINT UQ_currency_code UNIQUE (code)
    );
END;
GO

IF OBJECT_ID(N'dbo.spreadsheet_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.spreadsheet_status (
        id_spreadsheet_status INT IDENTITY(1,1) NOT NULL,
        code                  NVARCHAR(30)      NOT NULL,
        value                 NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_spreadsheet_status PRIMARY KEY CLUSTERED (id_spreadsheet_status),
        CONSTRAINT UQ_spreadsheet_status_code UNIQUE (code)
    );
END;
GO

IF OBJECT_ID(N'dbo.country', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.country (
        id_country INT IDENTITY(1,1) NOT NULL,
        name       NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_country PRIMARY KEY CLUSTERED (id_country),
        CONSTRAINT UQ_country_name UNIQUE (name)
    );
END;
GO

IF OBJECT_ID(N'dbo.role', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.role (
        id_role    INT IDENTITY(1,1) NOT NULL,
        code       NVARCHAR(30)      NOT NULL,   -- the application authorises by this code
        value      NVARCHAR(100)     NOT NULL,
        role_level INT               NOT NULL,   -- the higher, the more privileges
        CONSTRAINT PK_role PRIMARY KEY CLUSTERED (id_role),
        CONSTRAINT UQ_role_code UNIQUE (code)
    );
END;
GO

IF OBJECT_ID(N'dbo.user_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.user_status (
        id_user_status INT IDENTITY(1,1) NOT NULL,
        code           NVARCHAR(30)      NOT NULL,   -- ACTIVE or INACTIVE: only ACTIVE users can log in
        value          NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_user_status PRIMARY KEY CLUSTERED (id_user_status),
        CONSTRAINT UQ_user_status_code UNIQUE (code)
    );
END;
GO

-- ---------------------------------------------------------------------
-- 2. Client and user
-- ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.client', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.client (
        id_client       INT IDENTITY(1,1) NOT NULL,
        name            NVARCHAR(150)     NOT NULL,
        billing_address NVARCHAR(500)     NULL,
        account_number  NVARCHAR(100)     NOT NULL,
        country_id      INT               NOT NULL,
        CONSTRAINT PK_client PRIMARY KEY CLUSTERED (id_client),
        CONSTRAINT FK_client_country FOREIGN KEY (country_id)
            REFERENCES dbo.country (id_country)
    );

    CREATE NONCLUSTERED INDEX IX_client_country_id ON dbo.client (country_id);
    CREATE NONCLUSTERED INDEX IX_client_name       ON dbo.client (name);
END;
GO

IF OBJECT_ID(N'dbo.app_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_user (
        id_user  INT IDENTITY(1,1) NOT NULL,
        email    NVARCHAR(255)     NOT NULL,  -- always lowercase: the login looks it up in lowercase
        name     NVARCHAR(150)     NOT NULL,
        password NVARCHAR(255)     NOT NULL,  -- BCrypt hash, never the clear password
        role_id        INT         NOT NULL,
        user_status_id INT         NOT NULL,   -- only ACTIVE users can log in
        date_add DATETIME2(0)      NOT NULL
            CONSTRAINT DF_user_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_user PRIMARY KEY CLUSTERED (id_user),
        CONSTRAINT UQ_user_email UNIQUE (email),
        CONSTRAINT FK_user_role FOREIGN KEY (role_id)
            REFERENCES dbo.role (id_role),
        CONSTRAINT FK_user_status FOREIGN KEY (user_status_id)
            REFERENCES dbo.user_status (id_user_status)
    );
    CREATE NONCLUSTERED INDEX IX_app_user_role_id        ON dbo.app_user (role_id);
    CREATE NONCLUSTERED INDEX IX_app_user_user_status_id ON dbo.app_user (user_status_id);
END;
GO

-- One row per status change of a user: who changed it, the new status, a note and the date.
IF OBJECT_ID(N'dbo.user_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.user_history (
        id_user_history INT IDENTITY(1,1) NOT NULL,
        user_id         INT               NOT NULL,   -- the user whose status changed
        user_status_id  INT               NOT NULL,   -- the status it received
        changed_by_id   INT               NULL,       -- who made the change (NULL = the system or a migration)
        note            NVARCHAR(MAX)     NULL,
        date_add        DATETIME2(0)      NOT NULL
            CONSTRAINT DF_user_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_user_history PRIMARY KEY CLUSTERED (id_user_history),
        CONSTRAINT FK_user_history_user
            FOREIGN KEY (user_id) REFERENCES dbo.app_user (id_user),
        CONSTRAINT FK_user_history_status
            FOREIGN KEY (user_status_id) REFERENCES dbo.user_status (id_user_status),
        CONSTRAINT FK_user_history_changed_by
            FOREIGN KEY (changed_by_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_user_history_user_id       ON dbo.user_history (user_id, date_add);
    CREATE NONCLUSTERED INDEX IX_user_history_status_id     ON dbo.user_history (user_status_id);
    CREATE NONCLUSTERED INDEX IX_user_history_changed_by_id ON dbo.user_history (changed_by_id)
        WHERE changed_by_id IS NOT NULL;
END;
GO

-- ---------------------------------------------------------------------
-- 3. Spreadsheet (bank payment) and its matching with GP invoices
-- ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.spreadsheet', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.spreadsheet (
        id_spreadsheet       INT IDENTITY(1,1) NOT NULL,
        date_add             DATETIME2(0)      NOT NULL,  -- entered by the user, no default
        client_id            INT               NOT NULL,
        description          NVARCHAR(500)     NULL,
        invoice_id           NVARCHAR(50)      NOT NULL,  -- invoice identifier (not a foreign key)
        invoice_amount       DECIMAL(18,2)     NOT NULL,
        invoice_currency_id  INT               NOT NULL,
        received_amount      DECIMAL(18,2)     NULL,
        received_currency_id INT               NULL,
        CONSTRAINT PK_spreadsheet PRIMARY KEY CLUSTERED (id_spreadsheet),
        CONSTRAINT FK_spreadsheet_client
            FOREIGN KEY (client_id) REFERENCES dbo.client (id_client),
        CONSTRAINT FK_spreadsheet_invoice_currency
            FOREIGN KEY (invoice_currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT FK_spreadsheet_received_currency
            FOREIGN KEY (received_currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT CK_spreadsheet_invoice_amount CHECK (invoice_amount >= 0),
        CONSTRAINT CK_spreadsheet_received_amount CHECK (received_amount IS NULL OR received_amount >= 0),
        -- received amount and received currency go together
        CONSTRAINT CK_spreadsheet_received_pair CHECK (
            (received_amount IS NULL AND received_currency_id IS NULL)
            OR (received_amount IS NOT NULL AND received_currency_id IS NOT NULL)
        )
    );

    CREATE NONCLUSTERED INDEX IX_spreadsheet_client_id            ON dbo.spreadsheet (client_id);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_invoice_id           ON dbo.spreadsheet (invoice_id);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_invoice_currency_id  ON dbo.spreadsheet (invoice_currency_id);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_received_currency_id ON dbo.spreadsheet (received_currency_id)
        WHERE received_currency_id IS NOT NULL;
END;
GO

IF OBJECT_ID(N'dbo.spreadsheet_details', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.spreadsheet_details (
        id_spreadsheet_details INT IDENTITY(1,1) NOT NULL,
        spreadsheet_id         INT               NOT NULL,
        amount                 DECIMAL(18,2)     NOT NULL,
        currency_id            INT               NOT NULL,
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_spreadsheet_details_date_add DEFAULT (SYSDATETIME()),
        gp_id                  NVARCHAR(50)      NULL,  -- GP invoice identifier (not a foreign key)
        CONSTRAINT PK_spreadsheet_details PRIMARY KEY CLUSTERED (id_spreadsheet_details),
        CONSTRAINT FK_spreadsheet_details_spreadsheet
            FOREIGN KEY (spreadsheet_id) REFERENCES dbo.spreadsheet (id_spreadsheet),
        CONSTRAINT FK_spreadsheet_details_currency
            FOREIGN KEY (currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT CK_spreadsheet_details_amount CHECK (amount >= 0)
    );

    CREATE NONCLUSTERED INDEX IX_spreadsheet_details_spreadsheet_id ON dbo.spreadsheet_details (spreadsheet_id, date_add);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_details_currency_id    ON dbo.spreadsheet_details (currency_id);
    -- A GP invoice id belongs to ONE spreadsheet only (case-insensitive with the default collation).
    CREATE UNIQUE NONCLUSTERED INDEX UX_spreadsheet_details_gp_id ON dbo.spreadsheet_details (gp_id)
        WHERE gp_id IS NOT NULL;
END;
GO

IF OBJECT_ID(N'dbo.spreadsheet_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.spreadsheet_history (
        id_spreadsheet_history INT IDENTITY(1,1) NOT NULL,
        spreadsheet_id         INT               NOT NULL,
        spreadsheet_status_id  INT               NOT NULL,
        spreadsheet_details_id INT               NULL,
        user_id                INT               NOT NULL,
        note                   NVARCHAR(MAX)     NULL,
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_spreadsheet_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_spreadsheet_history PRIMARY KEY CLUSTERED (id_spreadsheet_history),
        CONSTRAINT FK_spreadsheet_history_spreadsheet
            FOREIGN KEY (spreadsheet_id) REFERENCES dbo.spreadsheet (id_spreadsheet),
        CONSTRAINT FK_spreadsheet_history_status
            FOREIGN KEY (spreadsheet_status_id) REFERENCES dbo.spreadsheet_status (id_spreadsheet_status),
        CONSTRAINT FK_spreadsheet_history_details
            FOREIGN KEY (spreadsheet_details_id) REFERENCES dbo.spreadsheet_details (id_spreadsheet_details),
        CONSTRAINT FK_spreadsheet_history_user
            FOREIGN KEY (user_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_id         ON dbo.spreadsheet_history (spreadsheet_id, date_add);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_status_id  ON dbo.spreadsheet_history (spreadsheet_status_id);
    CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_details_id ON dbo.spreadsheet_history (spreadsheet_details_id)
        WHERE spreadsheet_details_id IS NOT NULL;
    CREATE NONCLUSTERED INDEX IX_spreadsheet_history_user_id                ON dbo.spreadsheet_history (user_id);
END;
GO

IF OBJECT_ID(N'dbo.spreadsheet_attachments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.spreadsheet_attachments (
        id_spreadsheet_attachments INT IDENTITY(1,1) NOT NULL,
        spreadsheet_id             INT               NOT NULL,
        name                       NVARCHAR(255)     NOT NULL,
        path                       NVARCHAR(500)     NOT NULL,
        date_add                   DATETIME2(0)      NOT NULL
            CONSTRAINT DF_spreadsheet_attachments_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_spreadsheet_attachments PRIMARY KEY CLUSTERED (id_spreadsheet_attachments),
        CONSTRAINT FK_spreadsheet_attachments_spreadsheet
            FOREIGN KEY (spreadsheet_id) REFERENCES dbo.spreadsheet (id_spreadsheet)
    );

    CREATE NONCLUSTERED INDEX IX_spreadsheet_attachments_spreadsheet_id ON dbo.spreadsheet_attachments (spreadsheet_id);
END;
GO

-- ---------------------------------------------------------------------
-- 4. Audit log (one row per audited action; times in UTC)
-- ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.audit_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.audit_log (
        id_audit_log    BIGINT IDENTITY(1,1) NOT NULL,
        user_id         INT                  NULL,
        username        NVARCHAR(255)        NULL,
        action          NVARCHAR(40)         NOT NULL,
        entity_name     NVARCHAR(100)        NULL,
        entity_id       NVARCHAR(100)        NULL,
        description     NVARCHAR(1000)       NOT NULL,
        old_values      NVARCHAR(MAX)        NULL,
        new_values      NVARCHAR(MAX)        NULL,
        ip_address      NVARCHAR(100)        NULL,
        user_agent      NVARCHAR(1000)       NULL,
        event_timestamp DATETIME2(3)         NOT NULL
            CONSTRAINT DF_audit_log_timestamp DEFAULT (SYSUTCDATETIME()),
        status          NVARCHAR(20)         NOT NULL,
        additional_data NVARCHAR(MAX)        NULL,
        CONSTRAINT PK_audit_log PRIMARY KEY CLUSTERED (id_audit_log),
        CONSTRAINT FK_audit_log_user FOREIGN KEY (user_id) REFERENCES dbo.app_user (id_user),
        CONSTRAINT CK_audit_log_status CHECK (status IN ('SUCCESS', 'FAILURE'))
    );

    CREATE NONCLUSTERED INDEX IX_audit_log_timestamp ON dbo.audit_log (event_timestamp DESC);
    CREATE NONCLUSTERED INDEX IX_audit_log_user_id ON dbo.audit_log (user_id);
    CREATE NONCLUSTERED INDEX IX_audit_log_action ON dbo.audit_log (action);
    CREATE NONCLUSTERED INDEX IX_audit_log_entity ON dbo.audit_log (entity_name);
    CREATE NONCLUSTERED INDEX IX_audit_log_status ON dbo.audit_log (status);
END;
GO

-- ---------------------------------------------------------------------
-- 5. Reference data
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

-- Statuses of a spreadsheet (computed by the application, never typed by hand).
INSERT INTO dbo.spreadsheet_status (code, value)
SELECT v.code, v.value
FROM (VALUES
    (N'NOT MATCHED', N'Not matched'),
    (N'PARTIAL',     N'Partial'),
    (N'NOT RESOLVED',     N'Not resolved'),
    (N'COMPLETED',   N'Completed')
) AS v(code, value)
WHERE NOT EXISTS (SELECT 1 FROM dbo.spreadsheet_status s WHERE s.code = v.code);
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
-- 6. Demo data
-- ---------------------------------------------------------------------

-- Ten fictitious clients (invented names, addresses and account numbers).
INSERT INTO dbo.client (name, billing_address, account_number, country_id)
SELECT v.name, v.billing_address, v.account_number, c.id_country
FROM (VALUES
    (N'Aurora Trading Ltd',      N'14 Placeholder Avenue, Cape Town 8001',          N'ACC-1001', N'South Africa'),
    (N'Baobab Logistics SARL',   N'Lot 22 Rue Imaginaire, Antananarivo 101',        N'ACC-1002', N'Madagascar'),
    (N'Cedar Peak Holdings',     N'300 Sample Street, Vancouver BC V6B 1A1',        N'ACC-1003', N'Canada'),
    (N'Delta Harbour Shipping',  N'8 Fictive Kade, 3011 Rotterdam',                 N'ACC-1004', N'Netherlands'),
    (N'Ember Software GmbH',     N'27 Beispielweg, 10115 Berlin',                   N'ACC-1005', N'Germany'),
    (N'Fjord Analytics AS',      N'5 Eksempelgata, 0150 Oslo',                      N'ACC-1006', N'Norway'),
    (N'Granite Ridge Mining',    N'91 Example Road, Perth WA 6000',                 N'ACC-1007', N'Australia'),
    (N'Horizon Retail SAS',      N'42 Rue de l''Exemple, 69002 Lyon',               N'ACC-1008', N'France'),
    (N'Indigo Energy Ltd',       N'3 Specimen Lane, Port Louis',                    N'ACC-1009', N'Mauritius'),
    (N'Jade Lotus Imports',      N'66 Model Boulevard, Singapore 049315',           N'ACC-1010', N'Singapore')
) AS v(name, billing_address, account_number, country_name)
JOIN dbo.country c ON c.name = v.country_name
WHERE NOT EXISTS (SELECT 1 FROM dbo.client x WHERE x.name = v.name);
GO

-- The first administrator: ACTIVE, with the first row of its history.
INSERT INTO dbo.app_user (email, name, password, role_id, user_status_id)
SELECT N'admin@dataminesoftware.com', N'admin',
       N'$2a$10$YJyOE4l4ip2GJkL6GXmvTOL8mykSHOQJtJMyhRPLm6BKe/iuyg2E2',   -- BCrypt hash of: Datamine@2026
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

