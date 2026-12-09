# Invoice Manager: Hosting, Deployment and Support Guide

For the IT team that hosts the application and the developers who release it. Everything described here is in the
repository: infrastructure as code (`infra/`), container image (`invoice/Dockerfile`), database scripts
(`invoice/database/`) and pipeline (`.github/workflows/`).

## Contents

1. [Hosting](#1-hosting)
2. [Repository layout](#2-repository-layout)
3. [First setup (once)](#3-first-setup-once)
4. [Release](#4-release)
5. [Database changes](#5-database-changes)
6. [Rollback](#6-rollback)
7. [Backups and restore](#7-backups-and-restore)
8. [Monitoring and alerts](#8-monitoring-and-alerts)
9. [Security controls](#9-security-controls)
10. [Support and handover](#10-support-and-handover)
11. [Local development](#11-local-development)

---

## 1. Hosting

**Today** the application runs on a developer PC (Windows, local SQL Server, attachments in a local folder). It is
not used in production yet.

**Proposed:** Azure, with **test** and **production** as two separate, identical environments (same template
`infra/main.bicep`, one resource group each). The two differ only in long-term database backups, which are on in
production.

| Component | Azure service | Notes |
|---|---|---|
| Application | **App Service** (Linux container), plan B1 | Docker image built once by the pipeline, the same image in test and production |
| Image registry | **Container Registry** (Basic), shared by both environments | App Service pulls with its managed identity (no password) |
| Database | **Azure SQL Database**, `db_invoice`, tier **S0**, one per environment | Any SQL Server 2019+ also works |
| Database account | `invoice_app`: **read and write data only** | Schema changes are made by the pipeline (section 5) |
| Attachments | **Azure Files** share `attachments`, mounted at `/mnt/uploads` | See below |
| Sign-in | **Microsoft Entra ID**: one app registration per environment, app roles `ADMINISTRATOR` and `MEMBER` | Company accounts, MFA and Conditional Access; no password in the application |
| Secrets | **Key Vault**: `db-password`, `entra-client-secret` (read by App Service), `sql-admin-password` (break-glass) | No secret in the repository, the image or the App Service settings |
| Monitoring | **Application Insights** + Log Analytics, alert e-mails | Section 8 |

**Attachments** are files, not database rows. Each payment attachment is saved on the Azure Files share under a random
name (UUID); its full path (`/mnt/uploads/<uuid>.<ext>`) is saved in the database (`payment_attachments.path`), so the
mount path must never change once attachments exist. Limit: 20 MB per file. Allowed types: PDF, PNG, JPG, Excel,
Word, CSV; the content is checked against the extension.

**Access for Finance users:** a browser on `https://<app name>.azurewebsites.net` (or a company domain, see 3.6),
HTTPS only, sign-in with the company Microsoft account (Entra ID, with the company's MFA rules). Access is given in
Entra ID: a person needs the **Administrator** or **Member** app role of the environment, usually through a group
(3.1). The application account is created at the first sign-in; an administrator of the application can deactivate it
(Users page). Nothing is installed on the users' computers.

**Estimated cost per environment** (pay-as-you-go list prices, to be confirmed with the Azure pricing calculator for
the chosen region): App Service B1 ≈ 13 USD, SQL S0 ≈ 15 USD, storage, Key Vault and monitoring a few USD; the
registry (≈ 5 USD) is shared.

## 2. Repository layout

| Path | What it is |
|---|---|
| `infra/registry.bicep` | Container registry, shared, deployed once |
| `infra/main.bicep`, `infra/modules/` | One environment: App Service, SQL, Azure Files, Key Vault, monitoring, alerts, access rights |
| `infra/test.bicepparam`, `infra/prod.bicepparam` | Parameters of each environment (no secret: passwords come from environment variables) |
| `invoice/Dockerfile` | The image: Java 21, non-root user, Application Insights agent |
| `invoice/src/main/resources/application-prod.properties` | Settings of the deployed application (HTTPS, errors, session, pool) |
| `invoice/database/staging/table.sql`, `data.sql` | Schema and reference data of an empty database |
| `invoice/database/migrations/NNN-*.sql` | Numbered schema changes |
| `invoice/database/migrate.sh` | Applies them (section 5) |
| `invoice/database/azure/app-user.sql` | Creates `invoice_app` in Azure SQL |
| `.github/workflows/ci-cd.yml`, `deploy.yml` | Build, scan, deploy, rollback |

## 3. First setup (once)

Needs: Azure CLI 2.60+ with Bicep, `sqlcmd` (go-sqlcmd), an Azure account that is **Owner** of the resource groups
(the templates assign roles), and admin rights on the GitHub repository.

### 3.1 Identities

1. **GitHub deployment identity**: an Entra ID app registration (service principal) with **federated credentials**
   (no secret) for this repository:
   - subject `repo:<org>/<repo>:ref:refs/heads/main` (pushes the image),
   - subject `repo:<org>/<repo>:environment:test`,
   - subject `repo:<org>/<repo>:environment:production`.
2. **SQL administrators group**: an Entra ID group with the database administrators **and** the deployment service
   principal (the pipeline runs the migrations as this group).

3. **Sign-in app registration, one per environment** (`Invoice Manager - test`, `Invoice Manager - production`), by
   an Entra ID administrator:
   - single tenant; platform **Web**; the redirect URI is added after 3.3 (it needs the App Service address);
   - **App roles** (allowed member types: users/groups), values exactly `ADMINISTRATOR` (display name Administrator)
     and `MEMBER` (Member): the application reads the value in the `roles` claim;
   - a **client secret** (note its value and its expiry date: renew it before, 3.3 and section 10);
   - token configuration: optional claim `email` on the ID token (otherwise the sign-in name is used);
   - in **Enterprise applications**, the same application: *Assignment required* = **Yes**, then assign the
     groups, e.g. `Invoice Manager - Administrators` -> Administrator, `Invoice Manager - Members` -> Member. Separate
     groups for test and production keep test users out of production. Membership of the Administrators group is the
     administrator right of the application: decide who approves it (section 10).
   A person with both roles is an administrator; a person with none cannot sign in. Developers need a third
   registration with the redirect URI `http://localhost:8081/login/oauth2/code/entra` (section 11).

The templates give the deployment identity only what it needs: push to the registry, deploy its App Service, and
add or remove a firewall rule on its SQL server.

### 3.2 Registry

```bash
az group create -n rg-invoice-shared -l <region>
az deployment group create -g rg-invoice-shared -f infra/registry.bicep \
  -p name=<registry name> deployPrincipalId=<deployment service principal object id>
```

### 3.3 Environments

Fill in the `<...>` values of `infra/test.bicepparam` and `infra/prod.bicepparam`, then, for **test** (same steps
with `prod` for production):

```bash
export SQL_ADMIN_PASSWORD="$(openssl rand -base64 24)Aa1!"
export APP_DB_PASSWORD="$(openssl rand -base64 24)Aa1!"
export ENTRA_CLIENT_SECRET='<client secret of the sign-in app registration of this environment>'
az group create -n rg-invoice-test -l <region>
az deployment group create -g rg-invoice-test -f infra/main.bicep -p infra/test.bicepparam \
  --query properties.outputs
```

The outputs give the names used below and in GitHub. The passwords and the Entra ID secret are now in the
environment's Key Vault; nobody needs to know them. In the sign-in app registration of the environment, add the
redirect URI `<appUrl>/login/oauth2/code/entra` (`appUrl` is an output).

**Renewing the Entra ID client secret** (before it expires; sign-in fails afterwards): create a new secret in the app
registration, then `az keyvault secret set --vault-name <keyVaultName> -n entra-client-secret --value <new secret>`
and restart the App Service; delete the old secret.

> Running the template again later (to change a setting) puts the placeholder image back: add
> `-p containerImage=<registry>.azurecr.io/invoice:<deployed commit>` (shown by
> `az webapp config container show -g rg-invoice-test -n <web app>`), or run the deployment again (section 6).

### 3.4 Database account

Still in the same shell (it has `APP_DB_PASSWORD`), as a member of the SQL administrators group, with your IP
allowed on the SQL server firewall:

```bash
sqlcmd -S <sqlServerHost> -d db_invoice --authentication-method ActiveDirectoryDefault -b \
  -v APP_PASSWORD="$APP_DB_PASSWORD" -i invoice/database/azure/app-user.sql
```

The schema and the reference data are created by the first release (section 5). Remove your firewall rule afterwards.

### 3.5 GitHub

- Repository **secrets**: `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID` (the deployment identity),
  `CI_MSSQL_SA_PASSWORD`, `CI_DB_PASSWORD` (throw-away values for the CI database only).
- Repository **variable**: `ACR_NAME` (registry name).
- **Environments** `test` and `production`, each with variables `AZURE_RESOURCE_GROUP`, `AZURE_WEBAPP_NAME`,
  `SQL_SERVER_NAME`, `APP_URL` (template outputs). On `production`: **required reviewers** (the approval gate) and
  deployment branch `main` only.
- Branch protection on `main`: pull request with review, checks `secrets-scan`, `build-test`, `codeql` required.
- If the repository belongs to a GitHub **organisation**, the gitleaks action needs a free licence key
  (`GITLEAKS_LICENSE` secret, gitleaks.io).

### 3.6 First release and checks

1. Merge to `main`: the pipeline creates the schema, deploys test, then waits for approval for production.
2. Sign in with a company account that has the **Administrator** app role: the account is created with that role.
   The Finance users' accounts are created at their own first sign-in, with the role Entra ID gives them.
3. Add a payment with an attachment, open the attachment, restart the app
   (`az webapp restart`) and open it again: it must still be there (Azure Files).
4. Optional company domain: `az webapp config hostname add`, then a free App Service managed certificate
   (`az webapp config ssl create` + `bind`), and the redirect URI `https://<domain>/login/oauth2/code/entra` in the
   sign-in app registration.

## 4. Release

Every change goes through a pull request to `main`. The pipeline (`.github/workflows/ci-cd.yml`):

| Step | When | What |
|---|---|---|
| `secrets-scan` | PR and `main` | gitleaks: no password or key committed |
| `build-test` | PR and `main` | Creates a SQL Server database **with the release scripts** (`migrate.sh`), builds, runs the tests; Hibernate checks that the schema matches the code |
| `codeql` | PR and `main` | Static security analysis of the Java code |
| `image` | `main` | Builds the image, **scans it with Trivy before pushing** (stops at a fixable high or critical vulnerability), pushes `invoice:<commit SHA>` |
| `deploy-test` | `main` | Migrations, then the new image, then a smoke test (`/login` answers) |
| `deploy-production` | after test, **after approval** | The same image and the same steps on production |

A version is identified by its git commit SHA, which is also the image tag. Dependabot proposes updates of the Maven
dependencies, the base images and the GitHub actions every week or month; they go through the same pipeline.

## 5. Database changes

- A schema change is a new numbered script in `invoice/database/migrations/` (`024-what-it-does.sql`, next number),
  reviewed in the pull request, safe to run once.
- `invoice/database/migrate.sh` runs before each deployment, as the SQL administrators group, through a firewall rule
  opened for the pipeline runner only and removed afterwards:
  - empty database: `table.sql` (schema up to migration 023) and `data.sql` (reference data);
  - then every migration not yet listed in `dbo.schema_migration`, in order; migrations up to 023 are only recorded.
- A failing script stops the deployment: the application is not changed.
- `invoice_app` never changes the schema (the application only checks it at start-up).

**Rule for every migration:** the version currently running must keep working on the new schema (add first, remove
in a later release). This is what makes the application rollback of section 6 safe.

## 6. Rollback

**Application:** GitHub → Actions → `ci-cd` → **Run workflow**, choose the environment and give the commit SHA of the
previous version (the image tag; see the Actions history or `az acr repository show-tags -n <registry> --repository
invoice --orderby time_desc`). The pipeline checks that the image exists, runs it (no migration) and runs the smoke
test. Production still needs the approval. Takes a few minutes.

**Database** (only if a release damaged data): restore to a point in time before the release (section 7) as a new
database, check it, then swap the names (rename `db_invoice` to `db_invoice_old` and the restored one to `db_invoice`),
restart the app.

## 7. Backups and restore

| What | How | Retention |
|---|---|---|
| Database | Azure SQL automatic backups, point-in-time restore to any minute | 35 days (test and production) |
| Database, long term (production) | Weekly / monthly / yearly copies (`longTermBackups`) | 5 weeks / 12 months / 7 years |
| Attachments | Share soft delete (a deleted share can be recovered) | 30 days |
| Attachments, files | **To turn on once in production:** Azure Backup of the share (daily snapshots), see below | 30 days or more |
| Configuration | Everything in git (`infra/`) and Key Vault (soft delete and purge protection on) | git history; 90 days |

Azure Backup for the attachments share (production):

```bash
az backup vault create -g rg-invoice-prod -n rsv-invoice-prod -l <region>
az backup protection enable-for-azurefileshare -g rg-invoice-prod -v rsv-invoice-prod \
  --storage-account <storageAccountName> --azure-file-share attachments --policy-name <daily policy>
```

**Restore the database** to a point in time:

```bash
az sql db restore -g rg-invoice-prod -s <sqlServerName> -n db_invoice --dest-name db_invoice_restored \
  --time "2026-12-01T08:00:00Z"
```

**Restore test:** once per quarter, restore production into a new database of the test server, check it opens in the
application, delete it. Write down the date and the time it took.

## 8. Monitoring and alerts

- **Application Insights** (agent in the image, no code change): requests, response times, failures, exceptions,
  dependency calls (SQL), application logs, live metrics. Portal → `appi-invoice-<env>`.
- **App Service**: health check on `/login`; an instance that stops answering is restarted. Container logs:
  `az webapp log tail -g <rg> -n <web app>`.
- **Alerts** (e-mail to `alertEmail`): more than 5 server errors in 15 minutes, health check failing, database above
  90 % of its DTU, database storage above 85 %.
- Business audit trail (who changed what): the application's Audit page (administrators).

## 9. Security controls

| Area | Control |
|---|---|
| Transport | HTTPS only (`httpsOnly`, TLS 1.2+), Secure + HttpOnly + SameSite session cookie, HSTS; SQL connection encrypted with certificate check |
| Secrets | Key Vault only, read by managed identity; Key Vault references in App Service settings; no FTP or publishing password; pipeline signs in to Azure with OIDC (no stored Azure secret) |
| Database | `invoice_app` reads and writes data only; schema changes by an Entra ID group; firewall: Azure services, plus the pipeline runner only during migrations |
| Sign-in | Microsoft Entra ID (OpenID Connect, authorization code with PKCE, one tenant): MFA, Conditional Access, lockout and leavers handled by the company's Entra ID; access only with an app role (assignment required); no password stored by the application |
| Application | Spring Security: role-based access (role from Entra ID at each sign-in), sessions closed when an account is deactivated or its role changes, CSRF, Content-Security-Policy, attachments checked by content and served sandboxed, errors without internal details |
| Container | Non-root user, read-only application folder, base image updated by Dependabot, image scanned before it is pushed |
| Code | Secret scan, CodeQL, tests on every pull request; production deployment only from `main` after approval |

**Known limits, accepted for now:**
- The SQL server, Key Vault and storage account have public endpoints (protected by firewall, identity and keys).
  Stricter option: virtual network integration and private endpoints (about +20 USD per month per environment; the
  migrations then need a self-hosted runner).
- One App Service instance per environment: a restart or a deployment interrupts users for about a minute and logs
  them out (sessions are in memory). Zero-downtime deployments need a Standard plan with a staging slot.
- A person disabled in Entra ID, or whose app role is removed, keeps an open session until it ends (2 hours at most,
  `server.servlet.session.timeout`); deactivating the account in the Users page closes its sessions at once.
- Logging out of the application does not log out of Microsoft: on a shared computer, users must also sign out of
  their Microsoft account (or close the browser).

## 10. Support and handover

To be completed by the business and IT before go-live (names and contact points):

| Role | Who | Responsibilities |
|---|---|---|
| Business owner (Finance) | `<name>` | Priorities, accepts releases, approves production deployments |
| First contact for Finance users | `<application support mailbox / service desk queue>` | Receives incidents and questions, first diagnosis (Audit page, App Insights), escalates |
| Access approval | `<Finance owner>` | Approves membership of the Entra ID groups (who is Administrator, who is Member) |
| Entra ID administration | `<IT team>` | App registrations, group membership, client secret renewal, leavers |
| Application administrators | `<names>` | Deactivate accounts, reference data in the application |
| Hosting (IT / cloud team) | `<team>` | Azure subscription, App Service, network, certificates, access rights, cost |
| Database and backups | `<team>` | Azure SQL, restore tests (section 7), Key Vault and password rotation |
| Monitoring | `<team>` | Alert mailbox, App Insights, availability |
| Development (Java 21 / Spring Boot 4) | `<developer or team, capacity>` | Fixes, dependency updates (Dependabot), releases and rollbacks through the pipeline |

**Source repository:** `https://github.com/<organisation>/invoice`. Transfer it to the company's GitHub organisation
before handover, so that access does not depend on one person.

**Handover checklist:**
- [ ] Repository in the company organisation, at least two maintainers, branch protection on `main`.
- [ ] GitHub environments with reviewers from the business and IT.
- [ ] Azure: two owners per resource group; deployment identity and SQL administrators group documented.
- [ ] Alerts going to a shared mailbox, not a person.
- [ ] One release and one rollback done in test by the receiving team, using this guide.
- [ ] Restore test done once (section 7).
- [ ] Functional documentation: `SCENARIO.md` (business rules), `IMPORTS.md` (file formats), `CONVENTION.md`
      (code conventions).

## 11. Local development

Java 21, a local SQL Server with `db_invoice` (`invoice/database/staging/init.sql`, then `table.sql`, `data.sql`, or
`migrate.sh`), then `invoice/application-local.properties` (not committed) with `spring.datasource.password=...` and
the development app registration (3.1): `invoice.entra.tenant-id=...`, `invoice.entra.client-id=...`,
`invoice.entra.client-secret=...`, and run `InvoiceApplication` (port 8081). The application does not start without
them. The image can be tried locally with
`docker build -t invoice invoice && docker run -p 8080:8080 -e DB_URL=... -e DB_PASSWORD=... -e ENTRA_TENANT_ID=...
-e ENTRA_CLIENT_ID=... -e ENTRA_CLIENT_SECRET=... invoice` (redirect URI `http://localhost:8080/login/oauth2/code/entra`
in the development registration).
