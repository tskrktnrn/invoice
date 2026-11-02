-- =====================================================
-- Schéma SQL Server : spreadsheet / factures
-- =====================================================
 
-- ---------- Tables de référence ----------
 
CREATE TABLE dbo.currency (
    id_currency INT IDENTITY(1,1) NOT NULL,
    code        NVARCHAR(10)      NOT NULL,
    value       NVARCHAR(100)     NOT NULL,
    CONSTRAINT PK_currency PRIMARY KEY CLUSTERED (id_currency),
    CONSTRAINT UQ_currency_code UNIQUE (code)
);
GO

INSERT INTO dbo.currency (code, value)
VALUES ('USD', 'US Dollar');
GO
 
CREATE TABLE dbo.spreadsheet_status (
    id_spreadsheet_status INT IDENTITY(1,1) NOT NULL,
    code                  NVARCHAR(30)      NOT NULL,
    value                 NVARCHAR(100)     NOT NULL,
    CONSTRAINT PK_spreadsheet_status PRIMARY KEY CLUSTERED (id_spreadsheet_status),
    CONSTRAINT UQ_spreadsheet_status_code UNIQUE (code)
);
GO

INSERT INTO dbo.spreadsheet_status (code, value)
VALUES
    ('PARTIAL', 'Partial'),
    ('COMPLETED', 'Completed');
GO
 
CREATE TABLE dbo.country (
    id_country INT IDENTITY(1,1) NOT NULL,
    name       NVARCHAR(100)     NOT NULL,
    CONSTRAINT PK_country PRIMARY KEY CLUSTERED (id_country),
    CONSTRAINT UQ_country_name UNIQUE (name)
);
GO
 
-- ---------- Client ----------
 
CREATE TABLE dbo.client (
    id_client       INT IDENTITY(1,1) NOT NULL,
    name            NVARCHAR(150)     NOT NULL,
    billing_address NVARCHAR(500)     NULL,
    account_number  NVARCHAR(100)     NULL,
    country_id      INT               NOT NULL,
    CONSTRAINT PK_client PRIMARY KEY CLUSTERED (id_client),
    CONSTRAINT FK_client_country FOREIGN KEY (country_id)
        REFERENCES dbo.country (id_country)
);
GO
 
CREATE NONCLUSTERED INDEX IX_client_country_id ON dbo.client (country_id);
CREATE NONCLUSTERED INDEX IX_client_name       ON dbo.client (name);
GO
 
-- ---------- Utilisateur ----------
 
CREATE TABLE dbo.app_user (
    id_user  INT IDENTITY(1,1) NOT NULL,
    email    NVARCHAR(255)     NOT NULL,
    name     NVARCHAR(150)     NOT NULL,
    password NVARCHAR(255)     NOT NULL,  -- hash, jamais en clair
    date_add DATETIME2(0)      NOT NULL
        CONSTRAINT DF_user_date_add DEFAULT (SYSDATETIME()),
    CONSTRAINT PK_user PRIMARY KEY CLUSTERED (id_user),
    CONSTRAINT UQ_user_email UNIQUE (email)
);
GO
 
-- ---------- Spreadsheet ----------
 
CREATE TABLE dbo.spreadsheet (
    id_spreadsheet       INT IDENTITY(1,1) NOT NULL,
    date_add             DATETIME2(0)      NOT NULL,
    client_id            INT               NOT NULL,
    description          NVARCHAR(500)     NULL,
    invoice_id           NVARCHAR(50)      NOT NULL,  -- identifiant de facture (pas une FK)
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
    -- montant reçu et devise reçue vont ensemble
    CONSTRAINT CK_spreadsheet_received_pair CHECK (
        (received_amount IS NULL AND received_currency_id IS NULL)
        OR (received_amount IS NOT NULL AND received_currency_id IS NOT NULL)
    )
);
GO
 
CREATE NONCLUSTERED INDEX IX_spreadsheet_client_id            ON dbo.spreadsheet (client_id);
CREATE NONCLUSTERED INDEX IX_spreadsheet_invoice_id           ON dbo.spreadsheet (invoice_id);
CREATE NONCLUSTERED INDEX IX_spreadsheet_invoice_currency_id  ON dbo.spreadsheet (invoice_currency_id);
CREATE NONCLUSTERED INDEX IX_spreadsheet_received_currency_id ON dbo.spreadsheet (received_currency_id)
    WHERE received_currency_id IS NOT NULL;
GO
 
-- ---------- Spreadsheet details ----------
 
CREATE TABLE dbo.spreadsheet_details (
    id_spreadsheet_details INT IDENTITY(1,1) NOT NULL,
    spreadsheet_id         INT               NOT NULL,
    amount                 DECIMAL(18,2)     NOT NULL,
    currency_id            INT               NOT NULL,
    date_add               DATETIME2(0)      NOT NULL
        CONSTRAINT DF_spreadsheet_details_date_add DEFAULT (SYSDATETIME()),
    gp_id                  NVARCHAR(50)      NULL,  -- identifiant GP (pas une FK)
    CONSTRAINT PK_spreadsheet_details PRIMARY KEY CLUSTERED (id_spreadsheet_details),
    CONSTRAINT FK_spreadsheet_details_spreadsheet
        FOREIGN KEY (spreadsheet_id) REFERENCES dbo.spreadsheet (id_spreadsheet),
    CONSTRAINT FK_spreadsheet_details_currency
        FOREIGN KEY (currency_id) REFERENCES dbo.currency (id_currency),
    CONSTRAINT CK_spreadsheet_details_amount CHECK (amount >= 0)
);
GO
 
CREATE NONCLUSTERED INDEX IX_spreadsheet_details_spreadsheet_id ON dbo.spreadsheet_details (spreadsheet_id, date_add);
CREATE NONCLUSTERED INDEX IX_spreadsheet_details_currency_id    ON dbo.spreadsheet_details (currency_id);
CREATE NONCLUSTERED INDEX IX_spreadsheet_details_gp_id          ON dbo.spreadsheet_details (gp_id)
    WHERE gp_id IS NOT NULL;
GO
 
-- ---------- Spreadsheet history ----------
 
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
GO
 
CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_id        ON dbo.spreadsheet_history (spreadsheet_id, date_add);
CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_status_id ON dbo.spreadsheet_history (spreadsheet_status_id);
CREATE NONCLUSTERED INDEX IX_spreadsheet_history_spreadsheet_details_id ON dbo.spreadsheet_history (spreadsheet_details_id)
    WHERE spreadsheet_details_id IS NOT NULL;
CREATE NONCLUSTERED INDEX IX_spreadsheet_history_user_id               ON dbo.spreadsheet_history (user_id);
GO
 
-- ---------- Spreadsheet attachments ----------
 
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
GO
 
CREATE NONCLUSTERED INDEX IX_spreadsheet_attachments_spreadsheet_id ON dbo.spreadsheet_attachments (spreadsheet_id);
GO

CREATE TABLE dbo.audit_log (
    id_audit_log BIGINT IDENTITY(1,1) NOT NULL,
    user_id INT NULL, username NVARCHAR(255) NULL, action NVARCHAR(40) NOT NULL,
    entity_name NVARCHAR(100) NULL, entity_id NVARCHAR(100) NULL,
    description NVARCHAR(1000) NOT NULL, old_values NVARCHAR(MAX) NULL,
    new_values NVARCHAR(MAX) NULL, ip_address NVARCHAR(100) NULL,
    user_agent NVARCHAR(1000) NULL, event_timestamp DATETIME2(3) NOT NULL DEFAULT SYSUTCDATETIME(),
    status NVARCHAR(20) NOT NULL, additional_data NVARCHAR(MAX) NULL,
    CONSTRAINT PK_audit_log PRIMARY KEY CLUSTERED (id_audit_log),
    CONSTRAINT FK_audit_log_user FOREIGN KEY (user_id) REFERENCES dbo.app_user(id_user),
    CONSTRAINT CK_audit_log_status CHECK (status IN ('SUCCESS', 'FAILURE'))
);
GO
CREATE INDEX IX_audit_log_timestamp ON dbo.audit_log(event_timestamp DESC);
CREATE INDEX IX_audit_log_user_id ON dbo.audit_log(user_id);
CREATE INDEX IX_audit_log_action ON dbo.audit_log(action);
CREATE INDEX IX_audit_log_entity ON dbo.audit_log(entity_name);
CREATE INDEX IX_audit_log_status ON dbo.audit_log(status);
GO
 