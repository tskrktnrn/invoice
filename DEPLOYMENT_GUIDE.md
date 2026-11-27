# Invoice Manager: Production Deployment and Security Guide

> **Scope.** This guide covers deploying the Spring Boot application in [`invoice/`](invoice/) (Invoice Manager: payments, clients, GP invoices, users and audit log) to production, plus a security audit of the current code.
>
> **Status of this document.** It was written by reading the source code on branch `features/import` (last commit `a83024e`). Nothing was deployed and no application code or configuration was changed.
>
> **Update after the first review (code changes made).**
>
> | Done in the repository | Where |
> |---|---|
> | `application.properties` has no secret (values come from `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `INVOICE_UPLOAD_DIR`, or the untracked `invoice/application-local.properties`) | `src/main/resources/application.properties` |
> | Profiles: `prod` (no error details, 2 h session, pool) and `azure` (secure cookie, forwarded headers: use `SPRING_PROFILES_ACTIVE=prod,azure` behind a TLS proxy). The Windows install uses `prod` only, because it is plain HTTP on localhost. | `application-prod.properties`, `application-azure.properties` |
> | No default administrator any more: `data.sql` holds reference data only; the test account moved to `database/dev-only/`. The first administrator is created by the app at its first start (`FirstAdminInitializer`, properties `invoice.bootstrap-admin.*`, only when `app_user` is empty). On Azure, set those three settings once, start the app, then remove them. This replaces §3.3.5. | `config/FirstAdminInitializer.java` |
> | `init.sql` password replaced by a placeholder; the two receipt spreadsheets are no longer tracked | `database/staging/init.sql` |
> | `Dockerfile`, `.dockerignore`, CI/CD workflow, Dependabot | `invoice/Dockerfile`, `.github/` |
> | Windows scripts: first admin asked at setup, schema migrations after 023 applied (table `schema_migration`), backup before update and before migration, previous WAR kept and put back if the new one does not start, `-UpdateTomcat`, `restore-invoice.ps1`, `uninstall-invoice.ps1` (keeps the data unless `-RemoveData`, which takes a final backup first), backups verified, config file (password) no longer copied into backups, second-copy question in `install.cmd` | `invoice/deploy/windows/` |
>
> **Still to do by a person:** change every password that was ever committed (SEC-01, they stay in Git history), check whether the repository is public, decide on a history rewrite (§4.4), check `DOCUMENTATION.docx`, and add the GitHub secrets listed at the top of `.github/workflows/ci-cd.yml`.
>
> **How to read the labels**
>
> | Label | Meaning |
> |---|---|
> | ✅ **Verified** | Seen in the source code (a file path is given). |
> | ⚠️ **Assumption** | Not in the code. Confirm it before you act on it. |
> | 🔴 **Mandatory** | Do this before go-live. |
> | 🟡 **Recommended** | Do this soon. Go-live can happen without it. |
> | ⚪ **Optional** | Useful later, or only when the app grows. |
>
> All prices are **estimates in USD or EUR, excluding VAT**, based on public list prices known at the time of writing (pay-as-you-go, no reservations). Check them in the provider's pricing calculator before you commit.

---

## Table of Contents

1. [Application Architecture Analysis](#1-application-architecture-analysis)
2. [Deployment Strategy and Hosting Recommendations](#2-deployment-strategy-and-hosting-recommendations)
3. [Complete Deployment Roadmap](#3-complete-deployment-roadmap)
4. [Security Audit Before Deployment](#4-security-audit-before-deployment)
5. [Backup, Monitoring and Maintenance](#5-backup-monitoring-and-maintenance)
6. [CI/CD and Deployment Automation](#6-cicd-and-deployment-automation)
7. [Production Readiness Checklist](#7-production-readiness-checklist)
8. [Open Questions to Answer Before Go-Live](#8-open-questions-to-answer-before-go-live)

---

## 1. Application Architecture Analysis

### 1.1 Summary (✅ Verified)

| Area | What the code shows | Evidence |
|---|---|---|
| **Type** | A **monolith**. One server-rendered web app. There is no separate frontend project. | [`invoice/pom.xml`](invoice/pom.xml) |
| **Language / runtime** | Java **21** | `java.version=21` in `pom.xml` |
| **Framework** | Spring Boot **4.1.2** (Spring MVC, Spring Data JPA, Spring Security, Bean Validation) | `pom.xml` parent |
| **Frontend** | Thymeleaf templates, rendered on the server, plus vanilla JavaScript (`app.js`, `audit.js`, `money-history.js`) and one CSS file. Bootstrap 5.3.3, Bootstrap Icons 1.11.3 and Chart.js 4.4.7 come from the **jsDelivr CDN**. The Inter font comes from **Google Fonts**. | [`templates/fragments/header.html`](invoice/src/main/resources/templates/fragments/header.html), [`dashboard/dashboard.html`](invoice/src/main/resources/templates/dashboard/dashboard.html) |
| **Packaging** | **WAR**. `spring-boot-starter-tomcat` has `provided` scope and a `ServletInitializer` is present, so the same WAR can run with `java -jar` (embedded Tomcat) or inside an external Tomcat. | `pom.xml`, [`ServletInitializer.java`](invoice/src/main/java/sa/datamine/invoice/ServletInitializer.java) |
| **Build tool** | Maven Wrapper (`mvnw`, `mvnw.cmd`). `spring-boot-maven-plugin` is configured. OWASP `dependency-check-maven` 12.1.0 is configured but only runs on demand. | `pom.xml`, `.mvn/wrapper/maven-wrapper.properties` |
| **Database** | **Microsoft SQL Server** (`mssql-jdbc` driver), database `db_invoice`, login `invoice_app`. Hibernate runs with `ddl-auto=validate`: it checks the schema and never changes it. | [`application.properties`](invoice/src/main/resources/application.properties) |
| **Schema management** | Plain SQL scripts that are run **by hand**. There is no Flyway or Liquibase. A new database uses `staging/init.sql`, then `table.sql`, then `data.sql`. An existing database uses the numbered `migrations/0xx-*.sql` files (from 012 on). | [`invoice/database/`](invoice/database/) |
| **Main tables** | `app_user`, `role`, `user_status`, `user_history`, `audit_log`, `client`, `country`, `currency`, `payment`, `payment_details`, `payment_history`, `payment_attachments`, `payment_status`, `gp_invoice`, `gp_invoice_status`, `gp_invoice_status_history`. Two sequences: `seq_id_link` and `seq_client_id_link`. | `database/staging/table.sql`, `entity/*.java` |
| **Authentication** | Spring Security **form login** with email and password. Passwords are hashed with **BCrypt**. Sessions use the `JSESSIONID` cookie and are stored **in the JVM's memory**. | [`SecurityConfig.java`](invoice/src/main/java/sa/datamine/invoice/config/SecurityConfig.java) |
| **Authorization** | Two roles, `ADMINISTRATOR` and `MEMBER`. `/users/**`, `/audit-logs/**`, `/api/audit-logs/**` and `/gp-invoices/validate/**` are for administrators only. Every other page needs a logged-in user. `@EnableMethodSecurity` is on, and `@PreAuthorize` is used on the user and audit controllers. | `SecurityConfig.java`, `UserController.java`, `AuditLogController.java` |
| **Brute-force protection** | An in-memory counter. A login is blocked after 5 failures per email or 20 failures per IP within 15 minutes. | [`LoginAttemptService.java`](invoice/src/main/java/sa/datamine/invoice/security/LoginAttemptService.java) |
| **Audit** | Logins, logouts and data changes are written to the `audit_log` table, with the IP address and user agent. | `AuditService.java`, `security/Audit*Handler.java` |
| **File storage** | Payment attachments go to the **local file system**, in the `invoice.upload-dir` folder (default `uploads`, relative to the working directory). Each file gets a random UUID name. The **absolute path** is stored in `payment_attachments.path`. Accepted types are PDF, PNG, JPG, XLSX, XLS, DOCX, DOC and CSV, checked by extension and file signature. Limits are 20 MB per file and 25 MB per request. | [`PaymentService.java`](invoice/src/main/java/sa/datamine/invoice/service/PaymentService.java), [`AttachmentType.java`](invoice/src/main/java/sa/datamine/invoice/service/AttachmentType.java) |
| **Imports / exports** | Client and payment import from Excel/CSV with Apache POI 5.4.1. The uploaded file is kept **in the HTTP session** between preview and confirmation. An Excel report is exported from the dashboard. | `ClientImportService.java`, `PaymentCsvImportService.java`, `PaymentReportService.java`, `PaymentController.java` |
| **External integrations** | **None on the server side.** There are no outgoing HTTP calls, no e-mail and no third-party API. The only external dependencies are in the browser: jsDelivr and Google Fonts. | `grep` for `RestTemplate`, `WebClient`, `HttpClient`, `JavaMailSender` found nothing |
| **Background jobs** | **None.** There is no `@Scheduled` or `@Async` code. | `grep` found nothing |
| **Health / metrics** | **None.** Spring Boot Actuator is not a dependency. | `pom.xml` |
| **Tests** | One test only, `contextLoads`. | [`InvoiceApplicationTests.java`](invoice/src/test/java/sa/datamine/invoice/InvoiceApplicationTests.java) |
| **Configuration** | One file, `application.properties`. It holds the datasource URL, the user and the **password in clear text**. There is no Spring profile (`application-prod.properties`) and no use of environment variables. | `application.properties` |

### 1.2 Architecture diagram (current)

```mermaid
flowchart LR
    subgraph Browser["User browser"]
        UI["Thymeleaf HTML pages<br/>+ app.js / audit.js / money-history.js"]
    end

    subgraph CDN["Third-party CDNs (browser only)"]
        JSD["cdn.jsdelivr.net<br/>Bootstrap, Bootstrap Icons, Chart.js"]
        GF["fonts.googleapis.com<br/>fonts.gstatic.com"]
    end

    subgraph JVM["Spring Boot 4.1.2 - Java 21 (WAR, embedded Tomcat)"]
        SEC["Spring Security<br/>form login, BCrypt, CSRF, CSP,<br/>in-memory sessions + LoginAttemptService"]
        MVC["Controllers (MVC + /api/audit-logs JSON)"]
        SVC["Services<br/>payments, clients, GP invoices,<br/>matching, import (POI), report, audit"]
        REPO["Spring Data JPA / Hibernate<br/>ddl-auto=validate"]
    end

    FS[("Local folder<br/>invoice.upload-dir = uploads/")]
    DB[("SQL Server<br/>db_invoice<br/>login invoice_app")]

    UI -- "HTTPS (to be set up)" --> SEC --> MVC --> SVC --> REPO
    REPO -- "JDBC 1433<br/>encrypt=false today" --> DB
    SVC -- "read / write attachments" --> FS
    UI -. "CSS / JS / fonts" .-> JSD
    UI -. "fonts" .-> GF
```

### 1.3 Facts that shape the deployment

These come from the code and limit which hosting options will work:

1. **Single instance only, unless the code changes.** HTTP sessions, the brute-force counter and the session registry (`SessionRegistryImpl`) all live in memory. Two instances behind a load balancer would log users out at random and would each count failed logins on their own. Running several instances needs Spring Session (JDBC or Redis) and a shared login-attempt store.
2. **Persistent, stable file storage is needed.** Attachments are files on disk, and their *absolute* path is stored in the database. The upload folder must survive restarts and redeployments, and its absolute path must never change. If it does, every existing download fails until the `payment_attachments.path` rows are updated.
3. **The database must be SQL Server.** The scripts use T-SQL features: `SEQUENCE`, `NVARCHAR`, `IF OBJECT_ID(...)`, `GO` batches and `CREATE LOGIN`. Hosting options: SQL Server (Express, Standard), Azure SQL Database, Azure SQL Managed Instance, Amazon RDS for SQL Server or Google Cloud SQL for SQL Server.
4. **Memory.** An import keeps up to 20 MB (`byte[]`) per session, and Apache POI loads the whole workbook into memory. Plan for at least **1 GB of JVM heap**, and more if several users import at the same time.
5. **The app is low-traffic and internal.** It is a back-office finance tool: admin-created accounts, no self-registration, a 24 h session. ⚠️ *Assumption:* a few dozen users at most. This is why the recommended setup is a single instance.

---

## 2. Deployment Strategy and Hosting Recommendations

### 2.1 One artifact for every option: a Docker image

🟡 **Recommended.** Package the WAR in a Docker image. The same image then runs on a VPS (with Docker Compose) or on Azure App Service for Containers. A container also avoids one open question: Spring Boot 4 needs a Servlet 6.1 / Tomcat 11 container, and you would otherwise have to check that your host's managed Tomcat supports it. The embedded Tomcat in the WAR already matches.

### 2.2 Hosting options compared

| Criteria | **A. Budget: single VPS + Docker Compose** | **B. Recommended: Azure App Service (container) + Azure SQL Database** | **C. Growth: Azure multi-instance + WAF** |
|---|---|---|---|
| **Components** | One Linux VPS (Hetzner / OVHcloud / Scaleway) running Nginx, the app container and a SQL Server 2022 **Express** container | App Service Linux **B2** running the container, **Azure SQL Database S0**, Azure Files for uploads, Key Vault, Application Insights | App Service **P1v3 × 2+**, Azure SQL **General Purpose**, Blob Storage, Front Door + WAF, Spring Session (Azure SQL or Redis) |
| **Estimated monthly cost** | **≈ €15 to €25** | **≈ $50 to $70** | **≈ $500 to $1,000+** |
| **Performance** | Good for a small team. SQL Server Express limits: **10 GB per database**, 1 socket / 4 cores, about 1.4 GB buffer pool. | Good for a small team. S0 = 10 DTU, 250 GB. One click to scale up. | High. Scales out. |
| **Scalability** | Vertical only, done by hand | Vertical, quick. Horizontal needs code changes (see §1.3). | Horizontal, but **code changes are required** |
| **Security** | Everything is your job: OS patches, firewall, SSH, TLS, DB hardening | Managed TLS, managed DB patching, encryption at rest, Entra ID, Key Vault, private endpoints | Same as B, plus a WAF, DDoS protection and zone redundancy |
| **Ease of maintenance** | Highest effort. You run Linux and SQL Server yourself. | Low. The platform patches the OS and the DB. | Medium. More moving parts. |
| **DB compatibility** | 100 %. The scripts run as they are. | High. You need to adapt `init.sql` (no `USE`, no `CREATE LOGIN`; see §3.3). | Same as B |
| **Backups** | You do them: `sqlcmd BACKUP` + cron + off-site copy. **Express has no SQL Agent.** | Automatic point-in-time restore (7 to 35 days) + optional long-term retention. File share snapshots. | Same as B, plus geo-replication |
| **Support** | Provider ticket support. You handle SQL Server yourself. | Microsoft support plans (Developer ≈ $29/month, optional) | Microsoft Standard support or higher |
| **Regions / latency** | EU (DE, FI, FR), US. ⚠️ Pick the region closest to your users. | 60+ regions, including West Europe, France Central, UK South and South Africa North | Same, plus multi-region |
| **Best when** | Tight budget and a team that is comfortable running Linux | **Financial data, small team, no dedicated ops person** | Many users, several entities, uptime SLA required |

#### Other providers checked

| Provider / service | SQL Server support | Rough monthly cost (app + DB) | Why it is not the first choice |
|---|---|---|---|
| **AWS**: Elastic Beanstalk or ECS + **RDS for SQL Server Express** | Yes (Express, Web, Standard) | ≈ $40 to $80 | Works well, but more services to wire up (VPC, ALB, IAM). Not better than Azure for a SQL Server app. |
| **Google Cloud**: Cloud Run + **Cloud SQL for SQL Server** | Yes (Express, Web, Standard) | ≈ $50 to $100 | Cloud Run scales to zero and runs several instances. That breaks in-memory sessions and needs a network file mount for uploads. |
| **PaaS** (Render, Railway, Heroku, Fly.io) | **No managed SQL Server** | n/a | You would have to run SQL Server yourself elsewhere, so the PaaS benefit is gone. |
| **On-premises / company server** | Yes | Hardware + time | ⚠️ Possible if your company already runs SQL Server and Windows servers. Check with IT. |

#### Cost assumptions in detail

| Line | Option A | Option B |
|---|---|---|
| Compute | VPS with 4 vCPU / 8 GB RAM / 80 GB SSD (e.g. Hetzner CX32) ≈ **€8 to €12** | App Service Linux **B2** (2 cores, 3.5 GB) ≈ **$26** |
| Database | SQL Server 2022 Express: **free licence** | Azure SQL Database **S0** ≈ **$15** (Basic, at ≈ $5, is limited to 2 GB and 5 DTU: too small for comfort) |
| File storage | On the VPS disk | Azure Files, 10 GB ≈ **$1** |
| Backups | VPS snapshots (+20 %) ≈ **€2**, plus off-site storage (e.g. Storage Box 1 TB) ≈ **€4** | Included in Azure SQL. Azure Backup for the file share ≈ **$5** |
| Container registry | GitHub Container Registry: free tier ⚠️ (check your plan's storage) | GHCR or Azure Container Registry Basic ≈ **$5** |
| Monitoring | Self-hosted Uptime Kuma: free | Application Insights: first 5 GB/month free |
| Secrets | `.env` file, mode 600 | Key Vault ≈ **< $1** |
| Private DB network | Not needed (DB on the same host) | Private endpoint ≈ **$7** (recommended) |
| Domain | ≈ €10 to €15 **per year** | Same |
| **Total** | **≈ €15 to €25 / month** | **≈ $50 to $70 / month** |

### 2.3 Recommended architecture: Option B

**Choice: Azure App Service for Containers (Linux, B2) + Azure SQL Database (S0) + Azure Files mounted for uploads + Key Vault + Application Insights.**

Why:

1. **It runs on SQL Server.** The schema is written in T-SQL, and Azure SQL is the managed version of the same engine. There is no port to another database and no licence to manage. You only adapt the account creation (§3.3).
2. **The app holds financial data.** Payments, client accounts and GP invoices. Managed patching, encryption at rest (TDE on by default), automatic backups with point-in-time restore and private networking reduce risk more than they add cost.
3. **It fits the single-instance design.** One B2 instance matches §1.3 with no code change. "Always On" keeps it warm.
4. **The upload folder stays stable.** An Azure Files share mounted at a fixed path (for example `/mnt/uploads`) survives redeployments and restarts, so the absolute paths in `payment_attachments.path` stay valid.
5. ⚠️ **Your company likely already uses Microsoft 365** (the project lives in OneDrive and the DB is SQL Server). If so, Azure fits the existing billing and identity. Later you can protect the app with Entra ID ("Easy Auth") or log in to SQL with a managed identity.
6. **The upgrade path is clear.** Moving to Option C means a bigger SKU and code changes (Spring Session, Blob Storage). Nothing has to be moved.

**Choose Option A instead** if the budget must stay under about €25/month **and** someone on the team can take responsibility for Linux, SQL Server backups and patching. §3 includes the commands for both options.

### 2.4 Target architecture (Option B)

```mermaid
flowchart LR
    U["Users<br/>(browser)"] -- "HTTPS 443<br/>invoice.example.com" --> FE["App Service front end<br/>TLS termination, managed certificate"]

    subgraph RG["Azure resource group: rg-invoice-prod"]
        subgraph ASP["App Service Plan Linux B2"]
            APP["Web App for Containers<br/>invoice image (Java 21)<br/>port 8080, Always On"]
        end
        KV["Key Vault<br/>DB password"]
        AF[("Azure Files share<br/>mounted at /mnt/uploads")]
        AI["Application Insights<br/>+ Log Analytics"]
        subgraph VNET["VNet"]
            PE["Private endpoint"]
        end
        SQL[("Azure SQL Database S0<br/>db_invoice<br/>TDE, PITR backups")]
    end

    GH["GitHub Actions<br/>build, scan, push image"] -- "image" --> REG["Container registry<br/>(GHCR or ACR)"]
    REG --> APP
    FE --> APP
    APP -- "Key Vault reference" --> KV
    APP -- "SMB mount" --> AF
    APP -- "JDBC TLS 1433<br/>VNet integration" --> PE --> SQL
    APP -- "telemetry" --> AI
```

---

## 3. Complete Deployment Roadmap

The order matters. Do **3.1 (preparation and security fixes) before you create any infrastructure**, because several items are mandatory code and config changes.

### 3.1 Preparation (in the repository)

#### 3.1.1 🔴 Remove secrets from the repository and rotate them

`invoice/src/main/resources/application.properties` is listed in `invoice/.gitignore`, but it is **still tracked**: it was committed before the ignore rule was added. It contains the DB password in clear text, and the same password is in `database/staging/init.sql`. Several passwords are visible in the Git history (see finding **SEC-01**).

```bash
# 1. Stop tracking the file (it stays on your disk)
git rm --cached invoice/src/main/resources/application.properties

# 2. Commit a template without secrets instead (see 3.1.3)
git add invoice/src/main/resources/application.properties.example
git commit -m "chore: stop tracking application.properties, add example"
```

Then **change every password that was ever committed**, in every environment where it is used. Never reuse it for production. Rewriting the Git history is optional (§4.4). Rotating the passwords is not.

#### 3.1.2 🔴 Do not create the default administrator in production

`database/staging/data.sql` inserts `admin@dataminesoftware.com` and writes its **clear-text password in a comment** (finding **SEC-02**). For production, run the reference-data part of `data.sql` **without** the `app_user` / `user_history` inserts, then create the first administrator with a new password (§3.3.5).

#### 3.1.3 🔴 Move configuration to environment variables

Spring Boot maps environment variables to properties automatically (relaxed binding). For example, `SPRING_DATASOURCE_PASSWORD` sets `spring.datasource.password`, and `INVOICE_UPLOAD_DIR` sets `invoice.upload-dir`. The app reads them without any Java change.

Suggested `application.properties` to commit (it has no secrets; development values are defaults that the environment can override):

```properties
spring.application.name=invoice

# --- Database: provided by the environment in every non-local setup ---
spring.datasource.url=${DB_URL:jdbc:sqlserver://localhost:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=true}
spring.datasource.username=${DB_USERNAME:invoice_app}
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=com.microsoft.sqlserver.jdbc.SQLServerDriver
spring.jpa.properties.hibernate.use_nationalized_character_data=true
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.show-sql=false
spring.jpa.open-in-view=false

# --- Files ---
invoice.upload-dir=${INVOICE_UPLOAD_DIR:uploads}
spring.servlet.multipart.max-file-size=20MB
spring.servlet.multipart.max-request-size=25MB

spring.thymeleaf.cache=true
```

And a **production profile**, `application-prod.properties` (no secrets, so it can be committed). It is turned on with `SPRING_PROFILES_ACTIVE=prod`:

```properties
# Behind a reverse proxy (Nginx or the App Service front end): trust X-Forwarded-* from the proxy only.
server.forward-headers-strategy=native
server.tomcat.remoteip.internal-proxies=127\\.0\\.0\\.1|::1|10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2[0-9]|3[0-1])\\.\\d{1,3}\\.\\d{1,3}|169\\.254\\.\\d{1,3}\\.\\d{1,3}

# Session cookie
server.servlet.session.timeout=2h
server.servlet.session.cookie.http-only=true
server.servlet.session.cookie.secure=true
server.servlet.session.cookie.same-site=lax

# Errors: never expose internals
server.error.include-stacktrace=never
server.error.include-message=never
server.error.include-exception=false

# Connection pool (HikariCP)
spring.datasource.hikari.maximum-pool-size=10
spring.datasource.hikari.minimum-idle=2
spring.datasource.hikari.connection-timeout=20000
spring.datasource.hikari.max-lifetime=1500000

# Logs to stdout (collected by the platform / Docker)
logging.level.root=INFO
logging.level.org.hibernate.SQL=WARN
```

Why each important line is there:

- `forward-headers-strategy` + `internal-proxies` fix **SEC-03**. Without them, every request seems to come from the proxy's IP. The 20-failures-per-IP limit would then lock out **all** users at once, and the audit log would record the proxy's IP for everyone. Check the trusted range against your setup: for App Service, the front end's address range; for Option A, `127.0.0.1`, since Nginx runs on the same host.
- `cookie.secure=true` fixes **SEC-05**.
- `timeout=2h` instead of `24h` addresses **SEC-07**. Agree on the value with the users.
- `open-in-view=false` is good practice: no lazy loading of data while the page renders. ⚠️ **Test every page** after you change it. Some templates may rely on lazy associations. If a page fails, keep the default and plan the fix later.

Environment variables to define in production:

| Variable | Example (fake values) | Mandatory | Notes |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` | 🔴 | Turns on `application-prod.properties` |
| `DB_URL` | `jdbc:sqlserver://sql-invoice-prod.database.windows.net:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=false;hostNameInCertificate=*.database.windows.net;loginTimeout=30` | 🔴 | TLS on, and the certificate is checked (**SEC-04**) |
| `DB_USERNAME` | `invoice_app` | 🔴 | |
| `DB_PASSWORD` | *(from Key Vault / `.env`)* | 🔴 | Never in Git |
| `INVOICE_UPLOAD_DIR` | `/mnt/uploads` | 🔴 | An **absolute** path on persistent storage. Never change it afterwards. |
| `JAVA_TOOL_OPTIONS` | `-XX:MaxRAMPercentage=75 -Duser.timezone=UTC` | 🟡 | ⚠️ Check which time zone the payment dates assume before you fix it to UTC |
| `TZ` | `UTC` | 🟡 | Same as above |

#### 3.1.4 🔴 Fix the other "Critical" and "High" audit findings

See §4 for the full list. Before go-live, at least SEC-01 to SEC-05 must be closed.

#### 3.1.5 🟡 Dependencies and build

```bash
cd invoice
# Requires JDK 21 (the machine used for this review has Java 1.8 on its PATH: install Temurin 21)
./mvnw -B -ntp clean verify

# Known-vulnerability scan (already configured in pom.xml; NVD_API_KEY is free at nvd.nist.gov)
export NVD_API_KEY=xxxx
./mvnw -B org.owasp:dependency-check-maven:check
# report: invoice/target/dependency-check-report.html, the build fails at CVSS >= 7

# Available updates
./mvnw -B versions:display-dependency-updates versions:display-plugin-updates
```

- `spring-boot-devtools` is `runtime` + `optional`. ✅ The Spring Boot plugin leaves it out of the repackaged WAR. Check with `jar tf target/invoice-0.0.1-SNAPSHOT.war | grep devtools`, which should print nothing.
- 🟡 Set a release version instead of `0.0.1-SNAPSHOT` (for example `1.0.0`) so that you can tell deployments apart and roll back to a known version.

#### 3.1.6 🟡 Dockerfile (new file: `invoice/Dockerfile`)

```dockerfile
# ---- build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -ntp clean package -DskipTests

# ---- runtime ----
FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --home /app app \
 && mkdir -p /app /mnt/uploads && chown -R app:app /app /mnt/uploads
WORKDIR /app
COPY --from=build /src/target/invoice-*.war /app/invoice.war
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75" \
    SPRING_PROFILES_ACTIVE=prod \
    INVOICE_UPLOAD_DIR=/mnt/uploads
ENTRYPOINT ["java", "-jar", "/app/invoice.war"]
```

And `invoice/.dockerignore`:

```
target/
uploads/
.idea/
.vscode/
src/main/resources/application.properties.local
*.iml
```

> Why the container runs as non-root: if someone breaks into the app, a non-root user limits what they can do in the container and on any mounted volume.

#### 3.1.7 🟡 Clean up what does not belong in the deployed artifact

- `invoice/uploads/` holds development files, including an **`.html` file** uploaded before type checks existed. **Do not copy it to production** (see SEC-10).
- `database/staging/fictif.sql` (≈ 6,500 inserts of test data) and `reset.sql` (deletes all business data) must **never** be run on production. 🟡 Move them to a clearly named `database/dev-only/` folder.

### 3.2 Infrastructure setup

#### 3.2.B Option B (recommended): Azure

All commands use the Azure CLI (`az`). Resource names are examples.

```bash
# Variables
RG=rg-invoice-prod
LOC=westeurope            # ⚠️ pick the region closest to your users
PLAN=asp-invoice-prod
APP=app-invoice-prod      # must be globally unique
SQLSRV=sql-invoice-prod   # must be globally unique
DB=db_invoice
KV=kv-invoice-prod        # must be globally unique
ST=stinvoiceprod          # storage account, lowercase, globally unique

az login
az group create -n $RG -l $LOC

# 1. Networking: VNet with one subnet for App Service and one for the private endpoint
az network vnet create -g $RG -n vnet-invoice --address-prefix 10.20.0.0/16 \
  --subnet-name snet-app --subnet-prefix 10.20.1.0/24
az network vnet subnet create -g $RG --vnet-name vnet-invoice -n snet-data --address-prefixes 10.20.2.0/24
az network vnet subnet update -g $RG --vnet-name vnet-invoice -n snet-app \
  --delegations Microsoft.Web/serverFarms

# 2. App Service plan (Linux B2) + Web App for Containers
az appservice plan create -g $RG -n $PLAN --is-linux --sku B2
az webapp create -g $RG -p $PLAN -n $APP \
  --deployment-container-image-name ghcr.io/<org>/invoice:1.0.0
az webapp update -g $RG -n $APP --https-only true
az webapp config set -g $RG -n $APP --always-on true --min-tls-version 1.2 --ftps-state Disabled \
  --http20-enabled true
az webapp identity assign -g $RG -n $APP
az webapp vnet-integration add -g $RG -n $APP --vnet vnet-invoice --subnet snet-app

# 3. Storage for uploads (Azure Files), mounted at /mnt/uploads
az storage account create -g $RG -n $ST --sku Standard_LRS --kind StorageV2 \
  --min-tls-version TLS1_2 --allow-blob-public-access false
az storage share-rm create -g $RG --storage-account $ST -n uploads --quota 50
STKEY=$(az storage account keys list -g $RG -n $ST --query "[0].value" -o tsv)
az webapp config storage-account add -g $RG -n $APP --custom-id uploads \
  --storage-type AzureFiles --account-name $ST --share-name uploads \
  --access-key "$STKEY" --mount-path /mnt/uploads

# 4. Key Vault (RBAC) + read access for the app's managed identity
az keyvault create -g $RG -n $KV --enable-rbac-authorization true
APP_PRINCIPAL=$(az webapp identity show -g $RG -n $APP --query principalId -o tsv)
az role assignment create --assignee $APP_PRINCIPAL --role "Key Vault Secrets User" \
  --scope $(az keyvault show -n $KV --query id -o tsv)
```

> **No SSH, firewall or OS user to manage** in this option. The platform handles them. `--ftps-state Disabled` turns off the old FTP deployment channel. Keep the SCM/Kudu site restricted (§4.3).

#### 3.2.A Option A (budget): VPS with Ubuntu 24.04 LTS

**1. Provisioning.** Create a VPS (4 vCPU / 8 GB, Ubuntu 24.04) and add **your SSH public key** when you create it. Turn on the provider's snapshots and its cloud firewall.

**2. First login, admin user, SSH hardening**

```bash
ssh root@<server-ip>
adduser deploy && usermod -aG sudo deploy
mkdir -p /home/deploy/.ssh && cp ~/.ssh/authorized_keys /home/deploy/.ssh/
chown -R deploy:deploy /home/deploy/.ssh && chmod 700 /home/deploy/.ssh && chmod 600 /home/deploy/.ssh/authorized_keys

cat >/etc/ssh/sshd_config.d/10-hardening.conf <<'EOF'
PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
PubkeyAuthentication yes
MaxAuthTries 3
AllowUsers deploy
X11Forwarding no
EOF
sshd -t && systemctl reload ssh
# Open a NEW terminal and check that "ssh deploy@<server-ip>" works BEFORE you close this session.
```

**3. Updates, firewall, fail2ban**

```bash
sudo apt update && sudo apt -y full-upgrade
sudo apt -y install ufw fail2ban unattended-upgrades
sudo dpkg-reconfigure -plow unattended-upgrades

sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable        # 1433 (SQL Server) and 8080 (app) are NOT opened
sudo systemctl enable --now fail2ban
```

> ⚠️ Docker writes its own iptables rules and **goes around ufw** for published ports. That is why the Compose file below binds ports to `127.0.0.1` only.

**4. Docker Engine + Compose plugin**

```bash
curl -fsSL https://get.docker.com -o get-docker.sh && less get-docker.sh   # read it first
sudo sh get-docker.sh
sudo usermod -aG docker deploy   # note: docker group membership is root-equivalent
```

**5. Folders and secrets**

```bash
sudo mkdir -p /opt/invoice /srv/invoice/uploads /srv/invoice/mssql /srv/invoice/backups
sudo chown -R deploy:deploy /opt/invoice
sudo chown -R 10001:0 /srv/invoice/mssql          # the mssql user inside the SQL Server image
sudo chown -R 999:999 /srv/invoice/uploads         # adjust to the uid of the "app" user in the app image
cd /opt/invoice
umask 077 && cat > .env <<'EOF'
MSSQL_SA_PASSWORD=<generate: openssl rand -base64 32>
DB_PASSWORD=<generate: a different long random value>
EOF
chmod 600 .env
```

**6. `/opt/invoice/compose.yaml`**

```yaml
services:
  mssql:
    image: mcr.microsoft.com/mssql/server:2022-latest
    restart: unless-stopped
    environment:
      ACCEPT_EULA: "Y"
      MSSQL_PID: "Express"
      MSSQL_SA_PASSWORD: ${MSSQL_SA_PASSWORD}
    volumes:
      - /srv/invoice/mssql:/var/opt/mssql
      - /srv/invoice/backups:/var/opt/mssql/backup
    ports:
      - "127.0.0.1:1433:1433"     # admin access through an SSH tunnel only
    healthcheck:
      test: ["CMD-SHELL", "/opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P \"$$MSSQL_SA_PASSWORD\" -Q 'SELECT 1' || exit 1"]
      interval: 30s
      retries: 5
    mem_limit: 3g

  app:
    image: ghcr.io/<org>/invoice:1.0.0
    restart: unless-stopped
    depends_on:
      mssql:
        condition: service_healthy
    environment:
      SPRING_PROFILES_ACTIVE: prod
      DB_URL: "jdbc:sqlserver://mssql:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=true"
      DB_USERNAME: invoice_app
      DB_PASSWORD: ${DB_PASSWORD}
      INVOICE_UPLOAD_DIR: /mnt/uploads
      JAVA_TOOL_OPTIONS: "-XX:MaxRAMPercentage=75"
    volumes:
      - /srv/invoice/uploads:/mnt/uploads
    ports:
      - "127.0.0.1:8080:8080"
    mem_limit: 2g
    read_only: true
    tmpfs:
      - /tmp
    security_opt:
      - no-new-privileges:true
    cap_drop: [ALL]
```

> `trustServerCertificate=true` is acceptable **only** here, because the traffic stays on the Docker network inside one host. On any network you do not control, use a real certificate and `trustServerCertificate=false`.

### 3.3 Database deployment

#### 3.3.1 🔴 Create the database and the application account

**Option B (Azure SQL).** `init.sql` cannot run as it is: Azure SQL does not support `USE [master]` / `USE [db_invoice]`, and it uses **contained users** instead of server logins.

```bash
# Server with Entra ID admin (preferred), then the database
az sql server create -g $RG -n $SQLSRV -l $LOC \
  --enable-ad-only-auth false \
  --external-admin-principal-type User --external-admin-name <your-admin-upn> \
  --external-admin-sid $(az ad signed-in-user show --query id -o tsv) \
  --admin-user sqladmin --admin-password '<long random, stored in Key Vault>'
az sql db create -g $RG -s $SQLSRV -n $DB --service-objective S0 \
  --backup-storage-redundancy Zone   # or Geo / Local depending on region and budget
az sql server update -g $RG -n $SQLSRV --set minimalTlsVersion=1.2

# Private endpoint, then turn public access off
az network private-endpoint create -g $RG -n pe-sql-invoice --vnet-name vnet-invoice --subnet snet-data \
  --private-connection-resource-id $(az sql server show -g $RG -n $SQLSRV --query id -o tsv) \
  --group-id sqlServer --connection-name sql-invoice
az network private-dns zone create -g $RG -n privatelink.database.windows.net
az network private-dns link vnet create -g $RG -z privatelink.database.windows.net -n link-invoice \
  --virtual-network vnet-invoice --registration-enabled false
az network private-endpoint dns-zone-group create -g $RG --endpoint-name pe-sql-invoice -n default \
  --private-dns-zone privatelink.database.windows.net --zone-name sql
az sql server update -g $RG -n $SQLSRV --enable-public-network false
```

> To run the schema scripts from your workstation, briefly turn on public access with a firewall rule for **your IP only**, or run them from a jump host or Cloud Shell inside the VNet. Turn public access off again afterwards.

Then, connected **to `db_invoice`**, not to `master`), run the Azure version of `init.sql` steps 3 and 4:

```sql
-- Contained database user (replaces CREATE LOGIN + CREATE USER FOR LOGIN)
CREATE USER [invoice_app] WITH PASSWORD = '<long random password, stored in Key Vault>';
ALTER ROLE [db_datareader] ADD MEMBER [invoice_app];
ALTER ROLE [db_datawriter] ADD MEMBER [invoice_app];
-- Never db_owner / db_ddladmin: the app only validates the schema (ddl-auto=validate).
```

**Option A (SQL Server Express container).** `init.sql` runs as it is, but **change the password on the `CREATE LOGIN` line first** (SEC-01):

```bash
# Copy the scripts to the server, then:
docker compose exec -T mssql /opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P "$MSSQL_SA_PASSWORD" \
  -i /dev/stdin < database/staging/init.sql
```

#### 3.3.2 🔴 Create the schema

✅ `table.sql` already contains the changes from migrations 022 and 023 (`client.id_link`, `seq_client_id_link`, nullable `client.country_id`). A new production database therefore needs **`table.sql` + reference data only**, and none of the numbered migrations.

- For Azure SQL: **delete line 6 (`USE [db_invoice];`)** of `table.sql` and line 8 of `data.sql` from the copies you run, and connect straight to `db_invoice`.
- `table.sql` gives `invoice_app` `UPDATE` on both sequences, so the account must already exist (step 3.3.1).

```bash
# sqlcmd (go-sqlcmd or mssql-tools18). Entra ID login for Azure SQL:
sqlcmd -S $SQLSRV.database.windows.net -d db_invoice --authentication-method ActiveDirectoryDefault \
  -i table.azure.sql
```

#### 3.3.3 🔴 Reference data (seed)

Run `data.sql` **without the `app_user` and `user_history` inserts** (around lines 128 to 146). It loads the reference rows the app depends on: roles, user statuses, payment and GP invoice statuses, currencies (USD) and countries.

#### 3.3.4 🔴 Check the schema against the application

The app starts only if Hibernate's `validate` succeeds. The first start is therefore your schema test. Look for `Schema-validation:` errors in the logs.

#### 3.3.5 🔴 Create the first administrator

The app has no "first run" screen, so insert one administrator by hand with a **BCrypt hash you generate yourself**:

```bash
# Generate a BCrypt hash locally (Python with bcrypt, or htpasswd: "htpasswd -bnBC 10 '' 'TheNewPassword' | tr -d ':\n'")
python3 -c "import bcrypt,getpass; print(bcrypt.hashpw(getpass.getpass().encode(), bcrypt.gensalt(10)).decode())"
```

```sql
INSERT INTO dbo.app_user (email, name, password, role_id, user_status_id)
SELECT N'firstname.lastname@yourcompany.com', N'Firstname Lastname', N'<bcrypt hash>',
       r.id_role, s.id_user_status
FROM dbo.role r CROSS JOIN dbo.user_status s
WHERE r.code = N'ADMINISTRATOR' AND s.code = N'ACTIVE';

INSERT INTO dbo.user_history (user_id, user_status_id, changed_by_id, note)
SELECT u.id_user, u.user_status_id, u.id_user, N'Initial administrator'
FROM dbo.app_user u WHERE u.email = N'firstname.lastname@yourcompany.com';
```

> ⚠️ Check the `user_history` columns against `table.sql` before you run this. The statement copies the pattern used in `data.sql`. Then log in and create the other accounts from the **Users** screen. Use a named account, not a shared `admin`, so that the audit log shows who did what.

#### 3.3.6 Data migration from the development database (⚠️ only if you need it)

If you move data that already exists (payments, clients, GP invoices):

1. Export with `bcp` or SSMS *Generate Scripts (data only)*, or restore a `.bak` (Option A) / import a `.bacpac` (Azure SQL).
2. **Rewrite the attachment paths**, because the stored paths are absolute dev paths (for example `C:\Users\...\uploads\<uuid>.pdf`):
   ```sql
   -- Example: keep the file name, change the folder
   UPDATE dbo.payment_attachments
   SET path = N'/mnt/uploads/' + RIGHT(path, CHARINDEX('\', REVERSE(path)) - 1)
   WHERE path LIKE N'%\%';
   ```
3. Copy only the files that `payment_attachments` still references to the production share. Never copy the whole dev `uploads/` folder (SEC-10).
4. Do **not** bring over dev users, dev audit logs or the `fictif.sql` data.

#### 3.3.7 Connection pooling

HikariCP is the Spring Boot default. The `application-prod.properties` above sets a **maximum of 10 connections**, which is plenty for a small team. Azure SQL S0 allows about 60 concurrent workers, and Express has no hard connection limit.

#### 3.3.8 🔴 Backups and a restore test

- **Azure SQL:** backups are automatic (full, differential and log). Set point-in-time retention to **35 days** and add long-term retention:
  ```bash
  az sql db str-policy set -g $RG -s $SQLSRV -n $DB --retention-days 35 --diffbackup-hours 12
  az sql db ltr-policy set -g $RG -s $SQLSRV -n $DB --weekly-retention P8W --monthly-retention P12M --yearly-retention P5Y
  ```
- **Option A:** see §5.1.
- **Before go-live, restore once** to a new database (`az sql db restore --dest-name db_invoice_restoretest --time <UTC>`) and point a test copy of the app at it. A backup you have never restored is not a backup.

### 3.4 Application deployment

#### 3.4.1 Build and publish the image

```bash
cd invoice
docker build -t ghcr.io/<org>/invoice:1.0.0 .
echo $GHCR_TOKEN | docker login ghcr.io -u <user> --password-stdin
docker push ghcr.io/<org>/invoice:1.0.0
```

(This is automated in §6.)

#### 3.4.2 Option B: configure and start the Web App

```bash
# Secret in Key Vault, then referenced from the app settings (the value never appears in the app config)
az keyvault secret set --vault-name $KV -n db-password --value '<invoice_app password>'

az webapp config appsettings set -g $RG -n $APP --settings \
  SPRING_PROFILES_ACTIVE=prod \
  WEBSITES_PORT=8080 \
  WEBSITES_ENABLE_APP_SERVICE_STORAGE=false \
  INVOICE_UPLOAD_DIR=/mnt/uploads \
  DB_URL="jdbc:sqlserver://$SQLSRV.database.windows.net:1433;databaseName=$DB;encrypt=true;trustServerCertificate=false;hostNameInCertificate=*.database.windows.net;loginTimeout=30" \
  DB_USERNAME=invoice_app \
  DB_PASSWORD="@Microsoft.KeyVault(SecretUri=https://$KV.vault.azure.net/secrets/db-password/)" \
  JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

# Private registry credentials (GHCR read-only token, or ACR with managed identity)
az webapp config container set -g $RG -n $APP \
  --container-image-name ghcr.io/<org>/invoice:1.0.0 \
  --container-registry-url https://ghcr.io \
  --container-registry-user <user> --container-registry-password <read-only token>

az webapp restart -g $RG -n $APP
az webapp log tail -g $RG -n $APP     # look for "Started InvoiceApplication"
```

App Service ends TLS at its front end and forwards `X-Forwarded-Proto` / `X-Forwarded-For`. With `server.forward-headers-strategy=native` and the trusted-proxy setting, Spring sees the request as HTTPS and gets the real client IP. ⚠️ Check this in the audit log after the first login: the IP shown must be your public IP, not `169.254.x.x` or `10.x.x.x`.

#### 3.4.3 Option A: Nginx reverse proxy + Compose

```bash
cd /opt/invoice && docker compose pull && docker compose up -d && docker compose logs -f app
sudo apt -y install nginx
```

`/etc/nginx/sites-available/invoice`:

```nginx
server {
    listen 80;
    listen [::]:80;
    server_name invoice.example.com;
    location /.well-known/acme-challenge/ { root /var/www/certbot; }
    location / { return 301 https://$host$request_uri; }
}

server {
    listen 443 ssl;
    listen [::]:443 ssl;
    http2 on;
    server_name invoice.example.com;

    ssl_certificate     /etc/letsencrypt/live/invoice.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/invoice.example.com/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_prefer_server_ciphers off;
    ssl_session_cache shared:SSL:10m;

    server_tokens off;
    # Matches spring.servlet.multipart.max-request-size=25MB
    client_max_body_size 25m;

    # Spring Security already sends CSP, X-Frame-Options, X-Content-Type-Options and Cache-Control.
    # Do not duplicate them here. HSTS is added by Spring once the request is seen as HTTPS; add it here as well:
    add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;
    add_header Referrer-Policy "strict-origin-when-cross-origin" always;
    add_header Permissions-Policy "camera=(), microphone=(), geolocation=()" always;

    # Simple rate limit on the login form (brute force); the zone is defined in nginx.conf (http block)
    location = /login {
        limit_req zone=login burst=10 nodelay;
        proxy_pass http://127.0.0.1:8080;
        include /etc/nginx/snippets/invoice-proxy.conf;
    }

    location / {
        proxy_pass http://127.0.0.1:8080;
        include /etc/nginx/snippets/invoice-proxy.conf;
    }
}
```

`/etc/nginx/snippets/invoice-proxy.conf`:

```nginx
proxy_set_header Host              $host;
proxy_set_header X-Real-IP         $remote_addr;
proxy_set_header X-Forwarded-For   $remote_addr;   # overwrite, never append what the client sent
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host  $host;
proxy_read_timeout 120s;          # large imports and the Excel export
proxy_request_buffering on;
```

In `/etc/nginx/nginx.conf`, inside the `http { }` block:

```nginx
limit_req_zone $binary_remote_addr zone=login:10m rate=10r/m;
```

```bash
sudo ln -s /etc/nginx/sites-available/invoice /etc/nginx/sites-enabled/
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
```

**Process management.** `restart: unless-stopped` + `systemctl enable docker` restarts the containers after a crash or a reboot. Spring Boot serves the static files (`/css`, `/js`, `/images`) itself. They are small, so a separate static server is not needed.

### 3.5 Domain and HTTPS

| Step | Option B | Option A |
|---|---|---|
| DNS | `CNAME invoice` → `app-invoice-prod.azurewebsites.net` + `TXT asuid.invoice` = the verification ID | `A invoice` → server IPv4 (+ `AAAA` for IPv6) |
| Certificate | **App Service managed certificate** (free, renews automatically) | **Let's Encrypt** with certbot |
| Renewal | Automatic | `certbot.timer` (systemd), automatic |
| HTTP → HTTPS | `--https-only true` (done in §3.2.B) | `return 301` in Nginx (above) |

Option B:

```bash
az webapp config hostname add -g $RG --webapp-name $APP --hostname invoice.example.com
az webapp config ssl create -g $RG -n $APP --hostname invoice.example.com
az webapp config ssl bind -g $RG -n $APP --certificate-thumbprint <thumbprint> --ssl-type SNI
```

Option A:

```bash
sudo apt -y install certbot python3-certbot-nginx
sudo certbot --nginx -d invoice.example.com --redirect -m ops@yourcompany.com --agree-tos
sudo certbot renew --dry-run
systemctl list-timers | grep certbot
```

🟡 Optional extras: a `CAA` DNS record (`0 issue "letsencrypt.org"` or `"digicert.com"` for App Service managed certificates), and DNSSEC at your registrar.

**Secure cookie.** `server.servlet.session.cookie.secure=true` + `http-only=true` + `same-site=lax` (see `application-prod.properties`). Check it in the browser dev tools: after you log in, `JSESSIONID` must show **Secure** and **HttpOnly**.

### 3.6 Production validation

Run these checks after **every** first deployment, and the key ones after each release.

| # | Check | How | Expected |
|---|---|---|---|
| 1 | Availability | `curl -I https://invoice.example.com/login` | `200`, `Strict-Transport-Security` and `Content-Security-Policy` present |
| 2 | HTTP redirect | `curl -I http://invoice.example.com/` | `301` to `https://` |
| 3 | TLS grade | [SSL Labs](https://www.ssllabs.com/ssltest/) | A or A+ |
| 4 | Security headers | [securityheaders.com](https://securityheaders.com) | A |
| 5 | Login | Correct and wrong password; 6 wrong attempts on one email | Dashboard, `?error`, then `?locked` |
| 6 | Real client IP | Audit log page after the login | Your public IP, not the proxy's |
| 7 | Authorization | Log in as `MEMBER` and open `/users`, `/audit-logs`, `/api/audit-logs` | `403` page |
| 8 | CSRF | Send a `POST` with no `_csrf` token (`curl -X POST .../payments/...` with a valid session) | `403` |
| 9 | Cookie flags | DevTools → Application → Cookies | `JSESSIONID`: Secure, HttpOnly, SameSite=Lax |
| 10 | DB connectivity | App starts (schema `validate` OK); create and edit a currency or client | Saved, shown in the audit log |
| 11 | Upload | Add a PDF attachment to a payment; restart the app; open it again | Opens inline after the restart (the storage is persistent) |
| 12 | Refused upload | Rename an `.html` file to `.pdf` and upload it | Refused ("not a real PDF file") |
| 13 | Size limit | Upload a 30 MB file | `413` page (Nginx or Spring), no stack trace |
| 14 | Import | Client and payment import (preview + confirm) with a real file | Rows imported |
| 15 | Export | Excel export from the dashboard | `.xlsx` downloads and opens |
| 16 | CDN assets | Dashboard charts and icons show; no CSP errors in the console | No CSP errors |
| 17 | Error pages | `/does-not-exist` | Custom 404, no stack trace |
| 18 | Load (🟡) | See the k6 script below | p95 < 1 s for 10 users |

Simple load test with [k6](https://k6.io). Run it against a **pre-production copy**, never against production data:

```javascript
// k6 run -e BASE=https://invoice-staging.example.com -e USER=... -e PASS=... smoke.js
import http from 'k6/http';
import { check, sleep } from 'k6';
export const options = { vus: 10, duration: '2m', thresholds: { http_req_duration: ['p(95)<1000'] } };
export default function () {
  const base = __ENV.BASE;
  const page = http.get(`${base}/login`);
  const csrf = page.html().find('input[name=_csrf]').attr('value');
  const res = http.post(`${base}/login`, { email: __ENV.USER, password: __ENV.PASS, _csrf: csrf });
  check(res, { 'logged in': r => r.url.includes('/dashboard') });
  ['/dashboard', '/payments', '/clients', '/gp-invoices'].forEach(p => check(http.get(base + p), { [p]: r => r.status === 200 }));
  sleep(1);
}
```

> ⚠️ Use a test account that is **not** an administrator, and raise or turn off the login limits on staging only. Otherwise the test will trigger `LoginAttemptService`.

---

## 4. Security Audit Before Deployment

### 4.0 Summary of findings

| ID | Finding | Risk | Mandatory before go-live |
|---|---|---|---|
| SEC-01 | Database password committed in Git (current file + history) and reused in `init.sql` | **Critical** | 🔴 |
| SEC-02 | Default administrator with its clear-text password in `data.sql` | **Critical** | 🔴 |
| SEC-03 | Behind a proxy, every login comes from one IP: global lockout and wrong audit IPs | **High** | 🔴 |
| SEC-04 | JDBC connection with `encrypt=false;trustServerCertificate=true` | **High** | 🔴 |
| SEC-05 | Session cookie not forced to `Secure`; HSTS depends on proxy headers | **Medium** | 🔴 |
| SEC-06 | Business spreadsheets and a large Word document committed at the repository root | **High** *(if the data is real)* | 🔴 check |
| SEC-07 | 24-hour session lifetime for a financial application | **Medium** | 🟡 |
| SEC-08 | CDN scripts and styles have no Subresource Integrity; CSP allows the whole of jsDelivr | **Medium** | 🟡 |
| SEC-09 | Attachment paths stored as absolute paths | **Medium** (availability) | 🟡 |
| SEC-10 | Development `uploads/` folder holds an `.html` file from before type checks existed | **Low** | 🔴 do not migrate |
| SEC-11 | Every authenticated user can read and change every payment and client (no per-record ownership) | **Low / to confirm** | ⚠️ confirm with the business |
| SEC-12 | Brute-force counter and sessions kept in memory | **Low** | ⚪ |
| SEC-13 | No MFA | **Medium** | 🟡 |
| SEC-14 | Almost no automated tests (one `contextLoads`) | **Medium** (change safety) | 🟡 |
| SEC-15 | Personal data in the audit log (emails, IPs, user agents) with no retention rule | **Low** | 🟡 |
| SEC-16 | Dependencies: scan configured but never automated | **Medium** | 🟡 |

**Controls already in place (✅ verified, keep them):**

- BCrypt password hashing (`SecurityConfig.passwordEncoder`). Passwords must be 12 to 72 characters (`AppUserService.checkNewPassword`), and changing your own password requires the current one.
- **CSRF protection is on.** It is never turned off in `SecurityConfig`. The JS `fetch` POST in `app.js:295` sends the form's hidden `_csrf` field through `FormData`.
- **No CORS configuration**, so only same-origin requests are allowed. This is correct for a server-rendered app.
- **Strict CSP**: no inline scripts or styles, `object-src 'none'`, `frame-ancestors 'none'`, `form-action 'self'`. Spring Security also sends its default headers (`X-Content-Type-Options`, `X-Frame-Options: DENY`, `Cache-Control: no-store` on dynamic pages).
- **Session fixation protection** (`migrateSession`). Sessions are closed when a user's role, status or password changes (`UserSessions`).
- **The login does not reveal whether an account exists.** The status is checked after the password (`LoginAuthenticationProvider`).
- **SQL injection:** all queries go through Spring Data JPA (derived queries, or JPQL with parameters). The only native queries are constants (`SELECT NEXT VALUE FOR dbo.seq_...`) in `ClientRepository` and `PaymentRepository`.
- **XSS:** Thymeleaf escapes output by default and no `th:utext` is used. In the JS, `audit.js` escapes every value (`escapeHtml`) or uses `textContent`. `app.js` only puts fixed markup or server-rendered Thymeleaf fragments into `innerHTML`.
- **Uploads:** an allow-list of extensions, a **magic-byte check** (`AttachmentType.matches`), a random UUID file name, path normalization with a parent-directory check, downloads with an explicit content type, `Content-Disposition` and `Content-Security-Policy: sandbox`.
- **Excel export:** values are written with `setCellValue(String)`, so a value starting with `=` is stored as text and never as a formula. There is no formula injection.
- **Least-privilege DB account:** `db_datareader` + `db_datawriter` + `UPDATE` on the two sequences, and `ddl-auto=validate`.
- **No SSRF surface:** the server makes no outgoing HTTP calls.
- **Audit API:** page size capped at 100 (`AuditQueryService`, `Math.min(..., 100)`), and admin-only at both the URL and the method level.
- **No Actuator**, so no management endpoints are exposed by mistake.
- **Error pages** are custom templates (`templates/error/*.html`) that show a business reason. They never show the exception.

### 4.1 Authentication and Authorization

#### SEC-02: Default administrator with a known password, **Critical**

- **Where:** [`invoice/database/staging/data.sql`](invoice/database/staging/data.sql), lines 130 to 139. It inserts `admin@dataminesoftware.com` with role `ADMINISTRATOR`, and a comment next to the BCrypt hash gives the clear-text password.
- **Impact:** anyone who can read the repository (now or later, including forks and clones) can log in to production as an administrator, read all financial data, create accounts and read the audit log.
- **Fix:** never run this block in production. Create a named administrator with a freshly generated hash (§3.3.5). Remove the clear-text comment from the file. If a dev or staging database that others can reach was created with it, deactivate that account or change its password.
- **Example:** split `data.sql` into `data-reference.sql` (roles, statuses, currencies, countries) and `data-dev-users.sql` (dev-only accounts, no passwords in comments).

#### SEC-13: No multi-factor authentication, **Medium**

- **Where:** `SecurityConfig.formLogin`. Email and password are the only factors.
- **Impact:** a phished or reused password gives full access to payment data.
- **Fix (🟡, pick one):**
  - **Option B, no code change:** turn on **App Service Authentication (Easy Auth) with Microsoft Entra ID** in front of the app, limited to your tenant. Users then pass Entra ID (with your company's MFA and Conditional Access) *before* they reach the app's own login.
    ```bash
    az webapp auth microsoft update -g $RG -n $APP --client-id <app-registration-id> \
      --issuer https://login.microsoftonline.com/<tenant-id>/v2.0 --yes
    az webapp auth update -g $RG -n $APP --enabled true --action LoginWithAzureActiveDirectory
    ```
  - **Code change (later):** `spring-boot-starter-oauth2-client` with Entra ID as the login provider, mapping Entra users to `app_user` by email.
  - **Option A:** restrict access by VPN or IP allow-list in Nginx (`allow 203.0.113.0/24; deny all;`) if all users work from known networks.

#### SEC-11: No per-record access control (IDOR), **Low / to confirm**

- **Where:** `SecurityConfig`: `.anyRequest().authenticated()`. `PaymentController`, `ClientController` and `GpInvoiceController` load records by ID with no ownership check, and `/payments/attachments/{id}` serves any attachment to any logged-in user.
- **Impact:** any `MEMBER` can view, edit or delete any payment, client or attachment by changing the ID in the URL. This is **expected if every member is meant to see everything** (one shared finance team). It is a real IDOR if some data should be limited by entity, country or team.
- **Fix:** ⚠️ confirm the business rule. If data must be limited, add a scope (for example an entity on `client` and on `app_user`) and check it in the service layer (`findById` → `findByIdAndScope`). Also decide whether `MEMBER` should be allowed to **delete** payments, or only administrators. For example:
  ```java
  // SecurityConfig
  .requestMatchers(HttpMethod.POST, "/payments/*/delete", "/clients/*/delete").hasRole(Role.ADMINISTRATOR)
  ```
  (Check the real delete URLs in the controllers before you apply this.)

Password policy and RBAC are otherwise sound (see 4.0). Privilege escalation was checked: `/users/**` is admin-only both by URL and by `@PreAuthorize`, and GP invoice validation is checked again in `GpInvoiceService`.

### 4.2 Application Security

#### SEC-03: Client IP and brute-force protection behind a reverse proxy, **High**

- **Where:** [`AuditAuthenticationFailureHandler.java:39`](invoice/src/main/java/sa/datamine/invoice/security/AuditAuthenticationFailureHandler.java#L39) (`request.getRemoteAddr()`), [`LoginAuthenticationProvider.java:50`](invoice/src/main/java/sa/datamine/invoice/security/LoginAuthenticationProvider.java#L50), and `AuditService.java:105-109`. The code comment there says it expects Tomcat's `RemoteIpValve` to be set up, but no such configuration exists.
- **Impact:** behind Nginx or the App Service front end, `getRemoteAddr()` returns the proxy's address for **every** user. So:
  1. after 20 failed logins (from anyone) in 15 minutes, **all users are locked out** (`MAX_PER_IP = 20`), which makes an easy denial of service;
  2. the audit log records the same IP for everyone, so it is useless for an investigation.
- **Fix:** turn on Tomcat's remote-IP handling and trust **only** your proxy. With an open trust list, an attacker could send a fake `X-Forwarded-For` to dodge the per-IP limit.
  ```properties
  server.forward-headers-strategy=native
  server.tomcat.remoteip.internal-proxies=127\\.0\\.0\\.1|::1|10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}
  server.tomcat.remoteip.remote-ip-header=x-forwarded-for
  server.tomcat.remoteip.protocol-header=x-forwarded-proto
  ```
  In Nginx, **overwrite** the header (`proxy_set_header X-Forwarded-For $remote_addr;`) instead of appending to it. Add the Nginx `limit_req` on `/login` as a second layer (§3.4.3).

#### SEC-08: Third-party CDN without Subresource Integrity, **Medium**

- **Where:** [`fragments/header.html`](invoice/src/main/resources/templates/fragments/header.html) lines 10 to 15 (Bootstrap CSS, Bootstrap Icons CSS, Google Fonts) and [`dashboard/dashboard.html:281`](invoice/src/main/resources/templates/dashboard/dashboard.html#L281) (`chart.js@4.4.7` **script**). None has an `integrity` attribute. The CSP allows `script-src https://cdn.jsdelivr.net`, which means **any** npm package served by jsDelivr.
- **Impact:** if the CDN is compromised, or an attacker finds any HTML injection, a script from jsDelivr can run with the user's session. The CDNs also learn which users open the app (IP and referrer), and the app breaks if the CDN is unreachable.
- **Fix (pick one):**
  1. **Self-host** (preferred): copy the exact versions to `static/vendor/`, and drop `https://cdn.jsdelivr.net` (and Google Fonts) from the CSP. The CSP then becomes `script-src 'self'`.
  2. Keep the CDN but add SRI, and narrow the CSP to exact paths:
     ```html
     <script src="https://cdn.jsdelivr.net/npm/chart.js@4.4.7/dist/chart.umd.min.js"
             integrity="sha384-<hash from https://www.jsdelivr.com/package/npm/chart.js>"
             crossorigin="anonymous"></script>
     ```
     ```java
     + "script-src 'self' https://cdn.jsdelivr.net/npm/chart.js@4.4.7/; "
     ```

#### Rate limiting and brute force

✅ Already in place: 5 failures per email and 20 per IP in 15 minutes (`LoginAttemptService`). **Low** note: an attacker who knows a user's email can lock that user out for 15 minutes with 5 attempts. This is the trade-off of per-account lockout, and it is acceptable for an internal tool. The Nginx `limit_req` (Option A) or Entra ID in front (Option B) reduces it further.

#### File uploads

✅ Well protected (see 4.0). Remaining notes:

- **Low:** imports keep the raw file in the HTTP session (`PaymentController.IMPORT_FILE`, `ClientController`), up to 20 MB per session. Many open imports could fill the heap. Keep `-XX:MaxRAMPercentage=75` with ≥ 3.5 GB of RAM (B2), and watch the heap (§5).
- **Low:** POI parses untrusted XLSX files. POI's default "zip bomb" protection (`ZipSecureFile`) is on. Keep POI up to date (SEC-16).
- ⚪ **Optional:** scan uploaded files for malware (for example Microsoft Defender for Storage on the Azure Files account, or ClamAV on Option A), because these files are opened by finance staff.

#### Sensitive information exposure

✅ No stack traces (custom error templates). The `prod` profile sets `server.error.include-*` to `never` as extra protection. ✅ No secrets in logs. The only explicit log line is `ClientController.java:235`, which logs the file name and the exception, with no personal data.

### 4.3 Infrastructure Security

| Topic | Option B (Azure) | Option A (VPS) | Mandatory |
|---|---|---|---|
| Open ports | Only 443 (and 80 → redirect) on the front end | ufw: 22, 80, 443 only. Docker ports bound to `127.0.0.1`. | 🔴 |
| SSH | No SSH to the container in production. Restrict the **SCM (Kudu) site** with access restrictions (`az webapp config access-restriction add --scm-site true ...`). | Keys only, no root, `AllowUsers deploy`, fail2ban (§3.2.A) | 🔴 |
| Server users | Managed identity for Key Vault; least-privilege Azure RBAC (no Owner for day-to-day work) | `deploy` user with sudo; the app container runs as a non-root `app` user | 🔴 |
| Database exposure | Private endpoint, `--enable-public-network false`, TLS 1.2 minimum | SQL Server only on the Docker network and `127.0.0.1`; `sa` used only for admin work | 🔴 |
| HTTPS | `--https-only`, TLS 1.2 minimum, managed certificate | Let's Encrypt, `return 301`, TLS 1.2/1.3 | 🔴 |
| Security headers | From Spring (CSP etc.) + HSTS once forward headers work | Spring + HSTS, Referrer-Policy and Permissions-Policy in Nginx | 🔴 |
| Reverse proxy | Platform front end | `server_tokens off`, `client_max_body_size 25m`, overwrite `X-Forwarded-For` | 🔴 |
| Containers | Image based on `eclipse-temurin:21-jre`, non-root user, scanned in CI (Trivy) | Same, plus `read_only`, `cap_drop: ALL`, `no-new-privileges`, memory limits | 🟡 |
| Defender for Cloud | ⚪ Free tier recommendations; paid plans for App Service / SQL | n/a | ⚪ |

#### SEC-04: Database connection without encryption, **High**

- **Where:** [`application.properties`](invoice/src/main/resources/application.properties) line 2: `encrypt=false;trustServerCertificate=true`.
- **Impact:** if the app and the DB are on different hosts, credentials and financial data cross the network in clear text, or over a TLS connection that is open to a man-in-the-middle. Azure SQL refuses non-encrypted connections.
- **Fix:** `encrypt=true;trustServerCertificate=false;hostNameInCertificate=*.database.windows.net` (Azure SQL). Option A, where the DB is in a container on the same host, can keep `trustServerCertificate=true`, because the traffic never leaves the Docker bridge network.

#### SEC-05: Session cookie and HSTS depend on HTTPS being detected, **Medium**

- **Where:** `application.properties` sets `http-only` and `same-site` but **not** `server.servlet.session.cookie.secure`. Tomcat marks the cookie `Secure`, and Spring Security sends `Strict-Transport-Security`, only when the request is seen as HTTPS. Behind a TLS-ending proxy, that only happens once SEC-03 is fixed.
- **Impact:** the session cookie could be sent over plain HTTP (for example on an `http://` link before the redirect) and stolen on an untrusted network. Without HSTS, the first visit can be downgraded.
- **Fix:** `server.servlet.session.cookie.secure=true` in the `prod` profile, the forward-headers settings (SEC-03), and HSTS in Nginx for Option A.

### 4.4 Secrets and Sensitive Data

#### SEC-01: Database password in Git, **Critical**

- **Where:**
  - [`invoice/src/main/resources/application.properties`](invoice/src/main/resources/application.properties), line 4 (`spring.datasource.password=...`). The file is in `invoice/.gitignore` but **still tracked**, because it was committed before the rule was added.
  - The **same value** is on the `CREATE LOGIN` line of [`invoice/database/staging/init.sql`](invoice/database/staging/init.sql).
  - **Git history:** at least 10 commits changed this file (for example `92c418d`, `a96340d`, `1a3608c`, `7aa3a00`), with several different passwords.
  - The remote is `github.com/tskrktnrn/invoice`. ⚠️ **Check whether the repository is public**, and who has access to it and to its forks.
- **Impact:** anyone with read access to the repository has the DB credentials. If production reuses any of these passwords, or if a dev DB is reachable from a network, all payment data can be read and changed directly, with no audit trail.
- **Fix:**
  1. **Rotate**: every committed password is compromised. Production gets new, random passwords that never touch Git.
  2. Stop tracking the file (§3.1.1). Use environment variables or Key Vault (§3.1.3). In `init.sql`, replace the value with a placeholder (`<CHANGE_ME>`) or read it from a `sqlcmd` variable:
     ```sql
     CREATE LOGIN [invoice_app] WITH PASSWORD = N'$(INVOICE_APP_PASSWORD)', CHECK_POLICY = ON;
     ```
     ```bash
     sqlcmd ... -v INVOICE_APP_PASSWORD="$INVOICE_APP_PASSWORD" -i init.sql
     ```
  3. ⚪ Rewrite the history (only after rotation, and coordinated with everyone who has a clone):
     ```bash
     pip install git-filter-repo
     git filter-repo --path invoice/src/main/resources/application.properties --invert-paths
     # or replace the values: git filter-repo --replace-text replacements.txt
     git push --force --all && git push --force --tags
     ```
  4. Add secret scanning: GitHub *Secret scanning + Push protection* (free for public repos, part of GitHub Advanced Security for private ones), or `gitleaks` in CI (§6).

#### SEC-06: Business files committed at the repository root, **High if the data is real**

- **Where:** `HSBC Customer Receipts 2026.xlsx`, `Customer Receipts 2026 (1).xlsx` and `DOCUMENTATION.docx` (≈ 4 MB) at the root of the repository.
- **Impact:** ⚠️ *Not opened during this review.* The names suggest real bank receipts and customer payments. If so, anyone with repository access gets customer financial data, which may also be a GDPR or contract issue.
- **Fix:** check the content. If it is real, remove the files from the repository **and from the history** (`git filter-repo --path "HSBC Customer Receipts 2026.xlsx" --invert-paths ...`). Keep anonymized samples for import tests instead. Add `*.xlsx` (except test fixtures) to `.gitignore`.

#### SEC-15: Personal data in the audit log, **Low**

- **Where:** `AuditService` stores the email typed at failed logins, the IP, the user agent and old and new values of records.
- **Impact:** personal data kept forever, with no purge.
- ✅ **Passwords are never logged**: `AuthController` says so, the failure handler records only the email and a reason, and no `password` value is passed to `auditService.record`.
- **Fix (🟡):** define a retention period with your DPO (for example 1 to 3 years) and purge old rows with a scheduled SQL job (Azure: an Elastic Job or Automation runbook; Option A: cron + `sqlcmd`):
  ```sql
  DELETE FROM dbo.audit_log WHERE [timestamp] < DATEADD(YEAR, -2, SYSUTCDATETIME());  -- check the column name in table.sql
  ```

#### Production secrets management

| Secret | Where it lives in production | Who can read it |
|---|---|---|
| `invoice_app` DB password | Key Vault (B) / `/opt/invoice/.env` mode 600 (A) | App managed identity (B) / `deploy` + root (A) |
| SQL admin / `sa` password | Key Vault, used only for admin work | DBA / ops |
| Storage account key | App Service storage mount config (B) | Platform |
| Registry pull token | App Service container settings / `docker login` on the VPS | Read-only scope |
| CI secrets | GitHub **environment** secrets (`production`), with required reviewers | GitHub Actions only |

### 4.5 Dependencies

#### SEC-16: Dependency scanning not automated, **Medium**

- **Where:** `pom.xml` configures `dependency-check-maven` 12.1.0 with `failBuildOnCVSS=7`, but it is "not part of the normal build". There is no Dependabot or Renovate config.
- **Status:** ⚠️ No CVE scan was run during this review (it needs network access to the NVD). Spring Boot 4.1.2 and POI 5.4.1 are recent, but that is not proof that they have no CVEs.
- **Fix:**
  - Run `./mvnw org.owasp:dependency-check-maven:check` before go-live and fix anything with CVSS ≥ 7.
  - Add Dependabot (`.github/dependabot.yml`):
    ```yaml
    version: 2
    updates:
      - package-ecosystem: maven
        directory: /invoice
        schedule: { interval: weekly }
        groups:
          spring: { patterns: ["org.springframework*"] }
      - package-ecosystem: docker
        directory: /invoice
        schedule: { interval: weekly }
      - package-ecosystem: github-actions
        directory: /
        schedule: { interval: monthly }
    ```
  - Scan the image with Trivy in CI (§6).
- **Unnecessary dependencies:** none obvious. `lombok` (optional, compile only) and `spring-boot-devtools` (left out of the WAR) do not ship. `thymeleaf-extras-springsecurity6` is used by the templates (`sec:` attributes). ⚠️ Check that a Spring Security 7-compatible version is resolved (`./mvnw dependency:tree | grep thymeleaf-extras`).

#### SEC-07: 24-hour session, **Medium**

- **Where:** `application.properties`: `server.servlet.session.timeout=24h`.
- **Impact:** an unattended or shared computer stays logged in to the finance app for a whole day.
- **Fix:** `2h` (or less) in the `prod` profile. Sessions still end at logout, and when a user's role, status or password changes.

#### SEC-09: Absolute attachment paths, **Medium (availability)**

- **Where:** `PaymentService.java:223`: `attachment.setPath(storedPath.toString())`, where `storedPath` is absolute. The download (`PaymentController.java:232`) reads that path as it is.
- **Impact:** changing the upload folder, the host or the OS (Windows dev to Linux prod) breaks every existing download with a 404.
- **Fix:** 🟡 short term, set `INVOICE_UPLOAD_DIR` to a fixed absolute path and never change it. 🟡 Long term, store only the file name (the UUID) and resolve it against `invoice.upload-dir` when the file is read. That also guarantees reads can never leave the folder.

#### SEC-10: A development `.html` file in `uploads/`, **Low**

- **Where:** `invoice/uploads/45ef1f47-...html` (in `.gitignore`, local only).
- **Impact:** the download code serves unknown extensions as `application/octet-stream` + `attachment` + CSP `sandbox`, so it would not run in the app's origin. It is still a sign of a file uploaded before the type checks existed.
- **Fix:** never copy the dev `uploads/` folder to production. Copy only the files listed in `payment_attachments` (§3.3.6).

#### SEC-12: In-memory state, **Low**

- **Where:** `LoginAttemptService` (`ConcurrentHashMap`), `SessionRegistryImpl`, and the default Tomcat sessions.
- **Impact:** a restart (every deployment) logs everyone out and resets the brute-force counters. You cannot run more than one instance.
- **Fix:** ⚪ acceptable for Option A or B. For Option C, add `spring-session-jdbc` (SQL Server is supported) and move the counters to the database or Redis.

#### SEC-14: Test coverage, **Medium**

- **Where:** `src/test/java/.../InvoiceApplicationTests.java` contains only `contextLoads`.
- **Impact:** security rules (admin-only URLs, CSRF, upload checks) and money-matching logic can break without anyone noticing.
- **Fix (🟡):** start with security tests that need no database (`@WebMvcTest` + `spring-security-test`):
  ```java
  @WebMvcTest(UserController.class)
  @Import(SecurityConfig.class)
  class UserSecurityTest {
      @Autowired MockMvc mvc;
      @MockitoBean AppUserService users; // + the other collaborators the controller needs
      @Test @WithMockUser(roles = "MEMBER")
      void memberCannotListUsers() throws Exception {
          mvc.perform(get("/users")).andExpect(status().isForbidden());
      }
  }
  ```
  Add unit tests for `AttachmentType.matches`, `LoginAttemptService` and the payment matching rules.

---

## 5. Backup, Monitoring and Maintenance

### 5.1 Backups

| What | Option B (recommended) | Option A | Retention (suggested) |
|---|---|---|---|
| **Database** | Automatic Azure SQL backups, PITR 35 days + LTR weekly 8 weeks, monthly 12 months, yearly 5 years (§3.3.8) | Nightly `BACKUP DATABASE` (full) + copy off-site | 35 days daily, 12 monthly, ⚠️ yearly as your accounting rules require |
| **Attachments** | Azure Backup for Azure Files (daily snapshots), or at least share snapshots | `restic` / `rclone` of `/srv/invoice/uploads` to off-site storage | Same as the DB, so a restore stays consistent |
| **Configuration** | IaC / this guide + Key Vault soft-delete (90 days) + purge protection | `/opt/invoice` (compose + nginx), and `.env` encrypted off-site | Latest + previous versions |
| **Images** | Registry keeps every tagged version | Same | Last 10 releases |

Option A: nightly DB backup script (`/opt/invoice/backup.sh`, run by cron as `deploy`):

```bash
#!/usr/bin/env bash
set -euo pipefail
source /opt/invoice/.env
STAMP=$(date -u +%Y%m%dT%H%MZ)
docker compose -f /opt/invoice/compose.yaml exec -T mssql /opt/mssql-tools18/bin/sqlcmd -C -b \
  -S localhost -U sa -P "$MSSQL_SA_PASSWORD" \
  -Q "BACKUP DATABASE [db_invoice] TO DISK = N'/var/opt/mssql/backup/db_invoice_${STAMP}.bak' WITH CHECKSUM, COMPRESSION, INIT"
# Note: COMPRESSION is not supported on Express: remove it if the command fails.
find /srv/invoice/backups -name 'db_invoice_*.bak' -mtime +14 -delete
# Off-site copy (encrypted): restic repository on a storage box / S3-compatible bucket
restic -r "$RESTIC_REPOSITORY" backup /srv/invoice/backups /srv/invoice/uploads /opt/invoice --tag nightly
restic -r "$RESTIC_REPOSITORY" forget --keep-daily 35 --keep-monthly 12 --keep-yearly 5 --prune
```

```cron
15 2 * * * /opt/invoice/backup.sh >> /var/log/invoice-backup.log 2>&1
```

### 5.2 Disaster recovery

| Scenario | Target (suggested) | Procedure |
|---|---|---|
| Bad deployment | RTO 10 min | Redeploy the previous image tag (§5.5) |
| Data deleted or corrupted by mistake | RPO ≤ 10 min (B) / 24 h (A) | B: `az sql db restore` to a point in time → check → swap the connection string or copy the rows back. A: `RESTORE DATABASE ... FROM DISK` from the last `.bak` |
| Region / server lost | RTO ≤ 1 day | B: geo-restore the DB to another region + new App Service from this guide + restore the file share. A: new VPS + `restic restore` + `RESTORE DATABASE` |
| Secret leaked | 1 h | Rotate it in Key Vault / `.env`, restart the app, review the audit log and SQL logins |

🔴 **Test a full restore (DB + files) once before go-live, then every 6 months.** Write down how long it took.

### 5.3 Monitoring and logging

| Need | Option B tool | Option A tool |
|---|---|---|
| Error logs | Application Insights (Java auto-instrumentation: set `APPLICATIONINSIGHTS_CONNECTION_STRING`) + App Service log stream | `docker compose logs`, journald; ⚪ Grafana Loki or Better Stack |
| Application metrics (requests, errors, response time, JVM heap) | Application Insights | ⚪ Prometheus + Grafana (needs Actuator) |
| Server resources (CPU, RAM, disk) | App Service plan metrics + alerts | Netdata or `node_exporter`; the provider's monitoring |
| Uptime | Application Insights availability test on `/login` (every 5 min, 3 locations) | Uptime Kuma (self-hosted) or UptimeRobot (free tier) |
| Database | Azure SQL Insights / Query Performance Insight, DTU alerts > 80 % | `sys.dm_exec_query_stats`, disk space alerts; **watch the 10 GB Express limit** |
| Security events | Audit log page (`/audit-logs`); ⚪ Defender for Cloud | fail2ban logs, `/var/log/auth.log`, the app's audit log |

Alerts to create on day 1 (🔴):

```bash
# Example: HTTP 5xx > 5 in 5 min
az monitor metrics alert create -g $RG -n invoice-5xx --scopes $(az webapp show -g $RG -n $APP --query id -o tsv) \
  --condition "total Http5xx > 5" --window-size 5m --evaluation-frequency 1m --action <action-group-id>
# Also: CPU > 80 % for 15 min, memory working set > 85 %, SQL DTU > 80 %, storage > 80 %, availability test failed
```

⚪ **A health endpoint (code change, recommended later).** Add `spring-boot-starter-actuator`, expose only `health` (`management.endpoints.web.exposure.include=health`), and allow `/actuator/health` in `SecurityConfig`. Then point the App Service *Health check* and the uptime monitors at it. Never expose `env`, `heapdump` or `loggers`.

**Log rotation.** Option B: handled by the platform (set App Service log retention, for example 7 days, and Log Analytics retention 30 to 90 days). Option A: Docker `json-file` with limits, in `/etc/docker/daemon.json`:

```json
{ "log-driver": "json-file", "log-opts": { "max-size": "20m", "max-file": "5" } }
```

### 5.4 Updates

| Item | Frequency | How |
|---|---|---|
| OS security patches | Automatic (B) / `unattended-upgrades` daily, reboot window monthly (A) | §3.2.A |
| SQL Server | Automatic (B) / pull a new `2022-latest` CU image monthly, after a backup (A) | `docker compose pull mssql && docker compose up -d mssql` |
| Base image (Temurin 21 JRE) | Monthly, or when Dependabot or Trivy flags one | Rebuild + redeploy |
| Maven dependencies | Weekly Dependabot PRs; Spring Boot patch versions right away, minor versions planned | CI must pass |
| TLS certificates | Automatic | Check expiry with an alert (Uptime Kuma or App Insights both do this) |
| Access review | Quarterly | Deactivate leavers in **Users**; review Azure RBAC and GitHub access |

### 5.5 Rollback strategy

- **Application:** every release is an **immutable image tag** (`1.0.0`, `1.0.1`, ...; also tag the Git commit). Rollback = point the app at the previous tag:
  ```bash
  az webapp config container set -g $RG -n $APP --container-image-name ghcr.io/<org>/invoice:1.0.0
  # Option A: edit the tag in compose.yaml, then: docker compose up -d app
  ```
  ⚪ With App Service **Standard S1** (≈ $70/month) or higher, *deployment slots* let you deploy to `staging`, test, then swap with no downtime, and swap back to roll back.
- **Database:** the migrations are **forward-only** and not automatic. So:
  1. take an on-demand backup (A) or note the UTC time for PITR (B) **just before** you run a migration;
  2. prefer *expand / contract* changes (add a nullable column → deploy the app → fill it → make it required later), so that the previous image still works with the new schema;
  3. if a migration fails or breaks the app, restore to the noted time, then redeploy the previous image.

---

## 6. CI/CD and Deployment Automation

### 6.1 Is GitHub Actions a good fit?

**Yes.** The code is already on GitHub, the build is a standard Maven Wrapper build, and Actions has official actions for Java, Docker, GHCR, Azure and CodeQL. There is nothing extra to host. Use a GitHub **environment** called `production` with *required reviewers*, so that a deployment always waits for a human approval.

### 6.2 What to automate

| Stage | Automate | Tool | Notes |
|---|---|---|---|
| Code validation | ✅ | `./mvnw verify`, CodeQL (Java) | Fails on compile or test errors |
| Unit / integration tests | ✅ | JUnit; SQL Server **service container** loaded with `table.sql` | `contextLoads` connects to a DB: give it a real one in CI |
| Build | ✅ | Docker Buildx → GHCR | Tag = Git SHA + version |
| Security scanning | ✅ | `gitleaks` (secrets), OWASP Dependency-Check, Trivy (image), CodeQL | Fail on Critical/High |
| Deploy to production | ✅ with manual approval | `azure/webapps-deploy` / SSH + `docker compose` | Tagged releases only |
| DB migrations | ⚠️ **Semi-automatic** | `sqlcmd` step gated by approval, or Flyway later | See 6.4 |
| Rollback | ✅ | `workflow_dispatch` with an image tag input | Same job, older tag |

### 6.3 Sample pipeline: `.github/workflows/ci-cd.yml`

```yaml
name: ci-cd

on:
  pull_request:
  push:
    branches: [main]
    tags: ['v*.*.*']
  workflow_dispatch:
    inputs:
      image_tag:
        description: "Image tag to (re)deploy, e.g. v1.0.0 (rollback)"
        required: true

permissions:
  contents: read

env:
  IMAGE: ghcr.io/${{ github.repository_owner }}/invoice

jobs:
  secrets-scan:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }
      - uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}

  build-test:
    runs-on: ubuntu-latest
    services:
      mssql:
        image: mcr.microsoft.com/mssql/server:2022-latest
        env:
          ACCEPT_EULA: "Y"
          MSSQL_SA_PASSWORD: ${{ secrets.CI_MSSQL_SA_PASSWORD }}   # CI-only throwaway value
        ports: ['1433:1433']
        options: >-
          --health-cmd "/opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P \"$MSSQL_SA_PASSWORD\" -Q 'SELECT 1'"
          --health-interval 10s --health-retries 10
    defaults:
      run:
        working-directory: invoice
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21', cache: maven }
      - name: Install sqlcmd
        run: |
          curl -sSL https://github.com/microsoft/go-sqlcmd/releases/latest/download/sqlcmd-linux-amd64.tar.bz2 | tar -xj
          sudo mv sqlcmd /usr/local/bin/
      - name: Create CI database from the scripts
        env:
          SA: ${{ secrets.CI_MSSQL_SA_PASSWORD }}
          APP_PWD: ${{ secrets.CI_DB_PASSWORD }}
        run: |
          sqlcmd -S localhost -U sa -P "$SA" -C -Q "CREATE DATABASE db_invoice"
          sqlcmd -S localhost -U sa -P "$SA" -C -d db_invoice -Q \
            "CREATE LOGIN invoice_app WITH PASSWORD='$APP_PWD'; CREATE USER invoice_app FOR LOGIN invoice_app; \
             ALTER ROLE db_datareader ADD MEMBER invoice_app; ALTER ROLE db_datawriter ADD MEMBER invoice_app;"
          sqlcmd -S localhost -U sa -P "$SA" -C -b -i database/staging/table.sql
          # reference data only (no dev users); adapt once data.sql is split
          sqlcmd -S localhost -U sa -P "$SA" -C -b -i database/staging/data.sql
      - name: Build and test
        env:
          DB_URL: jdbc:sqlserver://localhost:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=true
          DB_USERNAME: invoice_app
          DB_PASSWORD: ${{ secrets.CI_DB_PASSWORD }}
        run: ./mvnw -B -ntp verify
      - name: OWASP Dependency-Check (fails at CVSS >= 7)
        env:
          NVD_API_KEY: ${{ secrets.NVD_API_KEY }}
        run: ./mvnw -B -ntp org.owasp:dependency-check-maven:check
      - uses: actions/upload-artifact@v4
        if: always()
        with: { name: dependency-check-report, path: invoice/target/dependency-check-report.html }

  codeql:
    runs-on: ubuntu-latest
    permissions: { security-events: write, contents: read }
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21', cache: maven }
      - uses: github/codeql-action/init@v3
        with: { languages: java-kotlin, build-mode: manual }
      - run: cd invoice && ./mvnw -B -ntp -DskipTests package
      - uses: github/codeql-action/analyze@v3

  image:
    if: github.event_name == 'push'
    needs: [secrets-scan, build-test, codeql]
    runs-on: ubuntu-latest
    permissions: { contents: read, packages: write }
    outputs:
      tag: ${{ steps.meta.outputs.version }}
    steps:
      - uses: actions/checkout@v4
      - uses: docker/setup-buildx-action@v3
      - uses: docker/login-action@v3
        with: { registry: ghcr.io, username: ${{ github.actor }}, password: ${{ secrets.GITHUB_TOKEN }} }
      - id: meta
        uses: docker/metadata-action@v5
        with:
          images: ${{ env.IMAGE }}
          tags: |
            type=semver,pattern=v{{version}}
            type=sha,prefix=sha-
      - uses: docker/build-push-action@v6
        with:
          context: invoice
          push: true
          tags: ${{ steps.meta.outputs.tags }}
          labels: ${{ steps.meta.outputs.labels }}
      - name: Trivy image scan
        uses: aquasecurity/trivy-action@0.28.0
        with:
          image-ref: ${{ env.IMAGE }}:${{ steps.meta.outputs.version }}
          severity: CRITICAL,HIGH
          exit-code: '1'
          ignore-unfixed: true

  deploy-production:
    if: startsWith(github.ref, 'refs/tags/v') || github.event_name == 'workflow_dispatch'
    needs: [image]
    runs-on: ubuntu-latest
    environment: production          # required reviewers = manual approval gate
    permissions: { id-token: write, contents: read }
    steps:
      - uses: azure/login@v2         # OIDC federated credential: no long-lived Azure secret in GitHub
        with:
          client-id: ${{ secrets.AZURE_CLIENT_ID }}
          tenant-id: ${{ secrets.AZURE_TENANT_ID }}
          subscription-id: ${{ secrets.AZURE_SUBSCRIPTION_ID }}
      - name: Deploy image
        uses: azure/webapps-deploy@v3
        with:
          app-name: app-invoice-prod
          images: ${{ env.IMAGE }}:${{ github.event.inputs.image_tag || needs.image.outputs.tag }}
      - name: Smoke test
        run: |
          for i in $(seq 1 30); do
            code=$(curl -s -o /dev/null -w '%{http_code}' https://invoice.example.com/login) && [ "$code" = 200 ] && exit 0
            sleep 10
          done
          echo "Smoke test failed"; exit 1
```

> **Option A deployment step** (instead of `azure/webapps-deploy`): use `appleboy/ssh-action` with a dedicated, key-only deploy user that runs `cd /opt/invoice && sed -i "s#invoice:.*#invoice:$TAG#" compose.yaml && docker compose pull app && docker compose up -d app`. Store the SSH private key as an **environment** secret.
>
> ⚠️ The `data.sql` step in CI also inserts the dev administrator. That is harmless in a throwaway CI database, but split the file (SEC-02) so that the same script is never run in production by mistake.
>
> ⚠️ Pin third-party actions to a commit SHA (for example `aquasecurity/trivy-action@<sha>`) for supply-chain safety. Dependabot (`github-actions` ecosystem) keeps them up to date.

### 6.4 Database migrations in the pipeline

Today, migrations are hand-written, numbered T-SQL files with no version table. Recommended path:

1. **Now (🔴):** run migrations **by hand** with `sqlcmd`, during a planned window, right after a backup or PITR timestamp. Keep a `migration_log` sheet: file, date, who ran it.
2. **Soon (🟡):** adopt **Flyway**, which supports SQL Server and Azure SQL. Rename the files to `V24__xxx.sql`, *baseline* the production DB at the current version (`flyway baseline -baselineVersion=23`), and keep the scripts idempotent as they are today. Run `flyway migrate` as a **separate, approved pipeline job** with a DDL-capable account, **not** from the app. The app account must keep `datareader` / `datawriter` only.
3. Do not set `spring.jpa.hibernate.ddl-auto=update` in production.

---

## 7. Production Readiness Checklist

### Application readiness
- [ ] 🔴 `application.properties` no longer tracked; the committed version has no secrets (SEC-01)
- [ ] 🔴 `application-prod.properties` created: forward headers, secure cookie, session timeout, error settings (SEC-03, SEC-05, SEC-07)
- [ ] 🔴 Builds with JDK 21: `./mvnw clean verify` passes
- [ ] 🔴 `spring-boot-devtools` absent from the WAR (`jar tf ... | grep devtools` prints nothing)
- [ ] 🟡 Release version set (not `0.0.1-SNAPSHOT`) and Git tag created
- [ ] 🟡 Dockerfile + `.dockerignore` added; image runs as non-root
- [ ] 🟡 CDN assets self-hosted, or SRI added and CSP narrowed (SEC-08)
- [ ] 🟡 Security tests added for admin-only URLs and upload checks (SEC-14)
- [ ] ⚠️ Business rule confirmed: may every member see, edit and delete every payment? (SEC-11)
- [ ] ⚠️ Time zone for payment dates confirmed (`user.timezone`)

### Infrastructure readiness
- [ ] 🔴 Hosting option chosen (B recommended) and region chosen near the users
- [ ] 🔴 App Service plan B2 (or VPS 4 vCPU / 8 GB) created
- [ ] 🔴 Persistent upload storage mounted at a fixed absolute path (`/mnt/uploads`)
- [ ] 🔴 Option A: SSH keys only, root login off, ufw (22/80/443), fail2ban, unattended-upgrades
- [ ] 🔴 Option B: HTTPS-only, TLS 1.2 minimum, FTPS off, SCM site restricted, managed identity on
- [ ] 🟡 Container hardening (read-only FS, `cap_drop`, memory limits)

### Database readiness
- [ ] 🔴 Production DB created (Azure SQL S0 / SQL Server Express)
- [ ] 🔴 `invoice_app` created with a **new** random password, `db_datareader` + `db_datawriter` only
- [ ] 🔴 `table.sql` applied (with no `USE` line on Azure SQL)
- [ ] 🔴 Reference data loaded **without** the default admin (SEC-02)
- [ ] 🔴 First named administrator created with a fresh BCrypt hash
- [ ] 🔴 App starts: Hibernate `validate` OK
- [ ] 🔴 DB not publicly reachable (private endpoint / `127.0.0.1` only); JDBC `encrypt=true` (SEC-04)
- [ ] 🔴 If data was migrated: attachment paths rewritten, and only referenced files copied (SEC-09, SEC-10)
- [ ] 🟡 Connection pool sized (max 10)

### Security readiness
- [ ] 🔴 Every password ever committed has been rotated; none reused in production (SEC-01)
- [ ] 🔴 Repository visibility and access checked; business spreadsheets reviewed and removed if real (SEC-06)
- [ ] 🔴 Secrets only in Key Vault / `.env` (mode 600) / GitHub environment secrets
- [ ] 🔴 Real client IP visible in the audit log; per-IP lockout tested (SEC-03)
- [ ] 🔴 Dependency-Check run, no CVSS ≥ 7 left open (SEC-16)
- [ ] 🟡 MFA in front of the app (Entra ID Easy Auth or VPN / IP allow-list) (SEC-13)
- [ ] 🟡 Secret scanning (gitleaks / GitHub push protection) turned on
- [ ] 🟡 Dependabot turned on
- [ ] ⚪ Git history rewritten to remove old secrets

### Domain and HTTPS readiness
- [ ] 🔴 DNS record created (CNAME + TXT for App Service, or A/AAAA for the VPS)
- [ ] 🔴 TLS certificate issued; automatic renewal checked (`certbot renew --dry-run` / managed certificate)
- [ ] 🔴 HTTP → HTTPS redirect works
- [ ] 🔴 HSTS header present
- [ ] 🔴 `JSESSIONID` is Secure + HttpOnly + SameSite=Lax
- [ ] ⚪ CAA record, DNSSEC

### Backup and recovery readiness
- [ ] 🔴 DB backups configured (PITR 35 days + LTR, or nightly `.bak` + off-site copy)
- [ ] 🔴 Upload folder backed up on the same schedule as the DB
- [ ] 🔴 **Full restore tested** (DB + files) and its duration written down
- [ ] 🔴 Rollback procedure written down; previous image tag kept
- [ ] 🟡 Disaster-recovery runbook shared with a second person

### Monitoring readiness
- [ ] 🔴 Logs collected (Application Insights / Docker logs with rotation)
- [ ] 🔴 Uptime check on `/login`, with alerts going to a real person
- [ ] 🔴 Alerts: 5xx errors, CPU, memory, DB DTU / disk, certificate expiry
- [ ] 🟡 Audit log retention rule agreed (SEC-15)
- [ ] ⚪ Actuator `health` endpoint + platform health check

### Final production validation
- [ ] 🔴 All 18 checks in §3.6 passed
- [ ] 🔴 SSL Labs grade A or better; securityheaders.com grade A
- [ ] 🔴 `MEMBER` gets 403 on `/users`, `/audit-logs`, `/api/audit-logs`, `/gp-invoices/validate/**`
- [ ] 🔴 Upload survives an app restart; a fake PDF is refused
- [ ] 🔴 Import, export and charts work in production
- [ ] 🟡 Load test (10 users, p95 < 1 s) on staging
- [ ] 🔴 Go-live communicated; first users created; dev accounts not present

---

## 8. Open Questions to Answer Before Go-Live

| # | Question | Why it matters | Where it affects this guide |
|---|---|---|---|
| 1 | How many users, and where are they? | Region, plan size, single instance | §2 |
| 2 | Does your company already have an Azure subscription / Microsoft 365 tenant, or an IT policy on hosting? | Option B vs. A vs. on-premises, Entra ID MFA | §2.3, SEC-13 |
| 3 | Is the GitHub repository public or private, and who has access? | Urgency of SEC-01 / SEC-06 | §4.4 |
| 4 | Do the `.xlsx` files at the repository root contain real customer or bank data? | Data exposure, history rewrite | SEC-06 |
| 5 | Do you need to move existing data from the dev database, or start empty? | Migration and path rewrite | §3.3.6 |
| 6 | Should all members see, edit and delete all payments, clients and attachments? | Possible IDOR / RBAC change | SEC-11 |
| 7 | How long must payment data and audit logs be kept (accounting law, GDPR)? | Backup retention, audit purge | §5.1, SEC-15 |
| 8 | Which time zone are payment dates in? | JVM `user.timezone` setting | §3.1.3 |
| 9 | Which availability is expected (business hours only, or 24/7)? Who is on call? | Alerts, B2 vs. S1 with slots | §5.3, §5.5 |
| 10 | Which domain name will you use, and who manages its DNS? | §3.5 | §3.5 |

---

*Maintenance of this document: update it when the architecture changes (a new external service, more instances, a change of storage) and after each security review.*
