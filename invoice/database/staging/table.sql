-- =====================================================================
-- table.sql - tables of the Invoice Manager (no data: run data.sql afterwards)
-- Safe to run again: a table that already exists is not created twice.
-- =====================================================================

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

IF OBJECT_ID(N'dbo.payment_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_status (
        id_payment_status INT IDENTITY(1,1) NOT NULL,
        code                  NVARCHAR(30)      NOT NULL,
        value                 NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_payment_status PRIMARY KEY CLUSTERED (id_payment_status),
        CONSTRAINT UQ_payment_status_code UNIQUE (code)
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

IF OBJECT_ID(N'dbo.gp_invoice_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice_status (
        id_gp_invoice_status INT IDENTITY(1,1) NOT NULL,
        code                 NVARCHAR(30)      NOT NULL,   -- PENDING VALIDATION or VALIDATED
        value                NVARCHAR(100)     NOT NULL,
        CONSTRAINT PK_gp_invoice_status PRIMARY KEY CLUSTERED (id_gp_invoice_status),
        CONSTRAINT UQ_gp_invoice_status_code UNIQUE (code)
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
        name            NVARCHAR(150)     NOT NULL,  -- what the bank gives: client or company name, bank account number...
        billing_address NVARCHAR(500)     NULL,
        cid             NVARCHAR(100)     NULL,      -- client ID in the internal system (CID001...), entered later, unique
        country_id      INT               NULL,      -- NULL: not given (or not found) by the client import
        id_link         INT               NULL,      -- clients linked together share it (dbo.seq_client_id_link); NULL = alone
        CONSTRAINT PK_client PRIMARY KEY CLUSTERED (id_client),
        CONSTRAINT FK_client_country FOREIGN KEY (country_id)
            REFERENCES dbo.country (id_country)
    );

    CREATE NONCLUSTERED INDEX IX_client_country_id ON dbo.client (country_id);
    CREATE NONCLUSTERED INDEX IX_client_name       ON dbo.client (name);
    -- Unique when given: any number of clients can still have no CID (NULL).
    CREATE UNIQUE NONCLUSTERED INDEX UQ_client_cid ON dbo.client (cid)
        WHERE cid IS NOT NULL;
    CREATE NONCLUSTERED INDEX IX_client_id_link    ON dbo.client (id_link)
        WHERE id_link IS NOT NULL;
END;
GO

-- One value per group of linked clients (client.id_link). Granted to the application account like seq_id_link.
IF OBJECT_ID(N'dbo.seq_client_id_link', N'SO') IS NULL
    CREATE SEQUENCE dbo.seq_client_id_link AS INT START WITH 1 INCREMENT BY 1;
GO

IF DATABASE_PRINCIPAL_ID(N'invoice_app') IS NOT NULL
    GRANT UPDATE ON OBJECT::dbo.seq_client_id_link TO invoice_app;
GO

IF OBJECT_ID(N'dbo.app_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_user (
        id_user  INT IDENTITY(1,1) NOT NULL,
        email    NVARCHAR(255)     NOT NULL,  -- always lowercase, from Entra ID at each sign-in
        name     NVARCHAR(150)     NOT NULL,  -- from Entra ID at each sign-in
        password NVARCHAR(255)     NULL,      -- no longer used (sign-in with Entra ID, migration 024): to be dropped
        entra_object_id NVARCHAR(36) NULL,    -- Entra ID object id: the link used at sign-in (NULL = not linked yet)
        role_id        INT         NOT NULL,  -- from the app roles of Entra ID at each sign-in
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
    -- Unique when given (a UNIQUE constraint would allow only one NULL).
    CREATE UNIQUE NONCLUSTERED INDEX UQ_app_user_entra_object_id ON dbo.app_user (entra_object_id)
        WHERE entra_object_id IS NOT NULL;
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
-- 3. GP invoice (invoice of the internal system) and the history of its status
-- ---------------------------------------------------------------------

IF OBJECT_ID(N'dbo.gp_invoice', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice (
        id_gp_invoice          INT IDENTITY(1,1) NOT NULL,
        reference              NVARCHAR(50)      NOT NULL,  -- GP invoice identifier (unique, case-insensitive)
        amount                 DECIMAL(18,2)     NOT NULL,
        currency_id            INT               NOT NULL,
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_gp_invoice_date_add DEFAULT (SYSDATETIME()),
        date_invoice           DATE              NULL,
        gp_invoice_status_id   INT               NOT NULL,  -- current status; every change is in the history
        CONSTRAINT PK_gp_invoice PRIMARY KEY CLUSTERED (id_gp_invoice),
        CONSTRAINT UQ_gp_invoice_reference UNIQUE (reference),
        CONSTRAINT FK_gp_invoice_currency
            FOREIGN KEY (currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT FK_gp_invoice_status
            FOREIGN KEY (gp_invoice_status_id) REFERENCES dbo.gp_invoice_status (id_gp_invoice_status),
        CONSTRAINT CK_gp_invoice_amount CHECK (amount >= 0)
    );

    CREATE NONCLUSTERED INDEX IX_gp_invoice_currency_id ON dbo.gp_invoice (currency_id);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_id   ON dbo.gp_invoice (gp_invoice_status_id);
END;
GO

-- One row per status given to a GP invoice: at creation, at validation, and back to pending after an update.
IF OBJECT_ID(N'dbo.gp_invoice_status_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.gp_invoice_status_history (
        id_gp_invoice_status_history INT IDENTITY(1,1) NOT NULL,
        gp_invoice_id                INT               NOT NULL,
        gp_invoice_status_id         INT               NOT NULL,   -- the status it received
        changed_by_id                INT               NULL,       -- who made the change (NULL = a migration)
        note                         NVARCHAR(MAX)     NULL,
        date_add                     DATETIME2(0)      NOT NULL
            CONSTRAINT DF_gp_invoice_status_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_gp_invoice_status_history PRIMARY KEY CLUSTERED (id_gp_invoice_status_history),
        CONSTRAINT FK_gp_invoice_status_history_gp_invoice
            FOREIGN KEY (gp_invoice_id) REFERENCES dbo.gp_invoice (id_gp_invoice),
        CONSTRAINT FK_gp_invoice_status_history_status
            FOREIGN KEY (gp_invoice_status_id) REFERENCES dbo.gp_invoice_status (id_gp_invoice_status),
        CONSTRAINT FK_gp_invoice_status_history_changed_by
            FOREIGN KEY (changed_by_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_gp_invoice_id
        ON dbo.gp_invoice_status_history (gp_invoice_id, date_add);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_status_id
        ON dbo.gp_invoice_status_history (gp_invoice_status_id);
    CREATE NONCLUSTERED INDEX IX_gp_invoice_status_history_changed_by_id
        ON dbo.gp_invoice_status_history (changed_by_id) WHERE changed_by_id IS NOT NULL;
END;
GO

-- ---------------------------------------------------------------------
-- 4. Payment (money received at the bank) and its matching with GP invoices
-- ---------------------------------------------------------------------

-- One value per group of linked payments (payment.id_link). NEXT VALUE FOR needs the UPDATE permission:
-- db_datawriter does not give it on a sequence, so it is granted to the application account.
IF OBJECT_ID(N'dbo.seq_id_link', N'SO') IS NULL
    CREATE SEQUENCE dbo.seq_id_link AS INT START WITH 1 INCREMENT BY 1;
GO

IF DATABASE_PRINCIPAL_ID(N'invoice_app') IS NOT NULL
    GRANT UPDATE ON OBJECT::dbo.seq_id_link TO invoice_app;
GO

IF OBJECT_ID(N'dbo.payment', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment (
        id_payment       INT IDENTITY(1,1) NOT NULL,
        date_payment         DATETIME2(0)      NOT NULL,  -- date of the payment, entered by the user
        client_id            INT               NULL,      -- NULL for an imported payment until a client is selected
        description          NVARCHAR(500)     NOT NULL,  -- typed, or given by the bank statement
        invoice_amount       DECIMAL(18,2)     NULL,
        invoice_currency_id  INT               NULL,      -- any currency
        received_amount      DECIMAL(18,2)     NOT NULL,
        received_currency_id INT               NOT NULL,  -- USD or ZAR (checked by the application)
        wht_amount           DECIMAL(18,2)     NULL,      -- withholding tax, free amount (invoice currency)
        id_link              INT               NULL,      -- payments linked together share it (dbo.seq_id_link); NULL = alone
        CONSTRAINT PK_payment PRIMARY KEY CLUSTERED (id_payment),
        CONSTRAINT FK_payment_client
            FOREIGN KEY (client_id) REFERENCES dbo.client (id_client),
        CONSTRAINT FK_payment_invoice_currency
            FOREIGN KEY (invoice_currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT FK_payment_received_currency
            FOREIGN KEY (received_currency_id) REFERENCES dbo.currency (id_currency),
        CONSTRAINT CK_payment_invoice_amount CHECK (invoice_amount IS NULL OR invoice_amount >= 0),
        CONSTRAINT CK_payment_received_amount CHECK (received_amount >= 0),
        CONSTRAINT CK_payment_wht_amount CHECK (wht_amount IS NULL OR wht_amount >= 0),
        -- invoice amount and invoice currency go together
        CONSTRAINT CK_payment_invoice_pair CHECK (
            (invoice_amount IS NULL AND invoice_currency_id IS NULL)
            OR (invoice_amount IS NOT NULL AND invoice_currency_id IS NOT NULL)
        )
    );

    CREATE NONCLUSTERED INDEX IX_payment_client_id            ON dbo.payment (client_id);
    CREATE NONCLUSTERED INDEX IX_payment_invoice_currency_id  ON dbo.payment (invoice_currency_id)
        WHERE invoice_currency_id IS NOT NULL;
    CREATE NONCLUSTERED INDEX IX_payment_received_currency_id ON dbo.payment (received_currency_id);
    CREATE NONCLUSTERED INDEX IX_payment_id_link              ON dbo.payment (id_link)
        WHERE id_link IS NOT NULL;
    CREATE NONCLUSTERED INDEX IX_payment_date_payment         ON dbo.payment (date_payment);
END;
GO

IF OBJECT_ID(N'dbo.payment_details', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_details (
        id_payment_details INT IDENTITY(1,1) NOT NULL,
        payment_id         INT               NOT NULL,
        gp_invoice_id      INT               NOT NULL,  -- the GP invoice (amount and currency are on it)
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_payment_details_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_payment_details PRIMARY KEY CLUSTERED (id_payment_details),
        CONSTRAINT FK_payment_details_payment
            FOREIGN KEY (payment_id) REFERENCES dbo.payment (id_payment),
        CONSTRAINT FK_payment_details_gp_invoice
            FOREIGN KEY (gp_invoice_id) REFERENCES dbo.gp_invoice (id_gp_invoice)
    );

    CREATE NONCLUSTERED INDEX IX_payment_details_payment_id ON dbo.payment_details (payment_id, date_add);
    -- A GP invoice belongs to ONE payment only.
    CREATE UNIQUE NONCLUSTERED INDEX UX_payment_details_gp_invoice_id ON dbo.payment_details (gp_invoice_id);
END;
GO

IF OBJECT_ID(N'dbo.payment_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_history (
        id_payment_history INT IDENTITY(1,1) NOT NULL,
        payment_id         INT               NOT NULL,
        payment_status_id  INT               NOT NULL,
        payment_details_id INT               NULL,
        user_id                INT               NOT NULL,
        note                   NVARCHAR(MAX)     NULL,
        date_add               DATETIME2(0)      NOT NULL
            CONSTRAINT DF_payment_history_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_payment_history PRIMARY KEY CLUSTERED (id_payment_history),
        CONSTRAINT FK_payment_history_payment
            FOREIGN KEY (payment_id) REFERENCES dbo.payment (id_payment),
        CONSTRAINT FK_payment_history_status
            FOREIGN KEY (payment_status_id) REFERENCES dbo.payment_status (id_payment_status),
        CONSTRAINT FK_payment_history_details
            FOREIGN KEY (payment_details_id) REFERENCES dbo.payment_details (id_payment_details),
        CONSTRAINT FK_payment_history_user
            FOREIGN KEY (user_id) REFERENCES dbo.app_user (id_user)
    );

    CREATE NONCLUSTERED INDEX IX_payment_history_payment_id         ON dbo.payment_history (payment_id, date_add);
    CREATE NONCLUSTERED INDEX IX_payment_history_payment_status_id  ON dbo.payment_history (payment_status_id);
    CREATE NONCLUSTERED INDEX IX_payment_history_payment_details_id ON dbo.payment_history (payment_details_id)
        WHERE payment_details_id IS NOT NULL;
    CREATE NONCLUSTERED INDEX IX_payment_history_user_id                ON dbo.payment_history (user_id);
END;
GO

IF OBJECT_ID(N'dbo.payment_attachments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_attachments (
        id_payment_attachments INT IDENTITY(1,1) NOT NULL,
        payment_id             INT               NOT NULL,
        name                       NVARCHAR(255)     NOT NULL,
        path                       NVARCHAR(500)     NOT NULL,
        date_add                   DATETIME2(0)      NOT NULL
            CONSTRAINT DF_payment_attachments_date_add DEFAULT (SYSDATETIME()),
        CONSTRAINT PK_payment_attachments PRIMARY KEY CLUSTERED (id_payment_attachments),
        CONSTRAINT FK_payment_attachments_payment
            FOREIGN KEY (payment_id) REFERENCES dbo.payment (id_payment)
    );

    CREATE NONCLUSTERED INDEX IX_payment_attachments_payment_id ON dbo.payment_attachments (payment_id);
END;
GO

-- ---------------------------------------------------------------------
-- 5. Audit log (one row per audited action; times in UTC)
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
