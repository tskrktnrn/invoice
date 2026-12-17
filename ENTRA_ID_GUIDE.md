# Microsoft Entra ID sign-in

Everything about how users sign in to Invoice Manager: how it works, what to set up in Entra ID, how to run it
locally and on Azure, how to manage access, and what to do when sign-in fails.

Related: [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md) (sections 3.1, 3.3, 10, 11) and [CONVENTION.md](CONVENTION.md)
(section 6.7).

> **New to Entra ID, or used to email and password sign-in?** Start with
> [section 11, Developer guide](#11-developer-guide-from-email-and-password-to-entra-id). It explains the ideas from
> the beginning and walks you through setting up your machine, step by step.

---

## 1. In short

- **Microsoft Entra ID is the only way in.** There is no email/password form, and the application stores **no
  passwords**. Passwords, MFA, Conditional Access, lockout and people leaving the company are all handled by Entra ID.
- **Protocol:** OpenID Connect, authorization code flow with **PKCE**, **single tenant** (company accounts only).
- **Roles come from Entra ID:** the app roles `ADMINISTRATOR` and `MEMBER` of the app registration, read from the
  `roles` claim of the ID token at each sign-in.
- **Accounts are created automatically** at the first sign-in. Name, email and role are refreshed from Entra ID at
  every sign-in.
- **The only thing decided inside the application** is the account status: an administrator can set a user
  **INACTIVE** on the Users screen to block them immediately.
- **The application will not start** without the three settings `tenant-id`, `client-id` and `client-secret`.

---

## 2. How a sign-in works

1. The user opens any page. If they have no session, they are sent to `/login`.
2. They click **Log in with Microsoft**, which goes to `/oauth2/authorization/entra`.
3. The browser is redirected to `https://login.microsoftonline.com/<tenant-id>/oauth2/v2.0/authorize`. Microsoft
   asks for the password and MFA as the company's policies require.
4. Microsoft redirects back to the **redirect URI** `<app address>/login/oauth2/code/entra` with a code.
5. The application exchanges the code for tokens (client ID + client secret + PKCE verifier) and checks the ID token
   (signature, issuer `https://login.microsoftonline.com/<tenant-id>/v2.0`, audience, expiry).
6. `EntraUserService` reads the token and decides:

   | Check | Result when it fails |
   |---|---|
   | The token has an email (`email` claim, otherwise `preferred_username`) and an object id (`oid`) | `/login?error` |
   | The `roles` claim contains `ADMINISTRATOR` or `MEMBER` | `/login?norole` |
   | The email is not already used by another account linked to a different Entra ID object id | `/login?error` |
   | The account status is ACTIVE | `/login?unavailable` |

7. On success, the user goes to the page they asked for (or the dashboard). Every success and refusal is written to
   the **audit log**, with the email.

The Entra ID endpoints are written in `SecurityConfig`, not discovered at startup, so the application starts even if
Microsoft cannot be reached.

### Role

| `roles` claim in the token | Role in the application |
|---|---|
| `ADMINISTRATOR` | Administrator |
| `MEMBER` | Member |
| both | Administrator (the highest wins) |
| neither | Refused (`/login?norole`) |

Administrators only: the Users screen, the audit log, and validating GP invoices.

### Account linking

At each sign-in, `AppUserService.signIn` finds the account:

1. by the **Entra ID object id** (`oid`), stored in `app_user.entra_object_id`;
2. otherwise by the **email**, only among accounts not yet linked to an object id (accounts created before Entra ID).
   The account is then linked to this object id for good;
3. otherwise a **new ACTIVE account** is created, with the history entry "Created at the first sign-in".

The name, email and role are then copied from the token. If the role changed, the user's **other open sessions are
closed**: their next page goes back to `/login?expired`.

### Sessions and logout

- Session length: **24 h** locally, **2 h** in production (`server.servlet.session.timeout`).
- **Log out** closes the application session only. The Microsoft session in the browser (Outlook, Teams...) stays
  open, so signing in again does not ask for a password.
- Changing a user's status on the Users screen, or a new role at sign-in, closes that user's other sessions at once.

---

## 3. The app registration

You need **one app registration per environment**. Most companies only let Entra ID administrators create them, so
you will usually ask IT.

| Environment | Suggested name | Redirect URI |
|---|---|---|
| Development | `Invoice Manager - dev` | `http://localhost:8081/login/oauth2/code/entra` (and `http://localhost:8080/...` to try the Docker image) |
| Test | `Invoice Manager - test` | `<test appUrl>/login/oauth2/code/entra` |
| Production | `Invoice Manager - production` | `<production appUrl>/login/oauth2/code/entra` |

The settings, the same for each registration:

| Where (Entra admin center) | Setting |
|---|---|
| App registrations → New registration | **Single tenant** (accounts in this organizational directory only) |
| Authentication | Platform **Web**, the redirect URI of the environment, **exactly** (scheme, host, port, path) |
| App roles | `Administrator`, value **`ADMINISTRATOR`**; `Member`, value **`MEMBER`**; allowed member types: Users/Groups. The values must match exactly |
| Token configuration | Optional claim **`email`** on the **ID** token. Without it, the sign-in name (UPN) is used as the email |
| Certificates & secrets | One **client secret**. Write down its **expiry date** |
| Enterprise applications → the same app → Properties | **Assignment required = Yes**, so only assigned people can get a token |
| Enterprise applications → Users and groups | Assign groups to the roles, e.g. `Invoice Manager - Administrators` → Administrator, `Invoice Manager - Members` → Member |

Good to know:

- Use **separate groups** for test and production, so that test users cannot reach production.
- Membership of the Administrators group **is** the administrator right of the application. Decide who approves it.
- **No API permissions** are needed beyond the default `User.Read`. The application asks only for the scopes
  `openid profile email`.
- On Azure, the tenant ID is taken from the Azure subscription (`tenant()` in `infra/main.bicep`). The app
  registrations must be in the **same tenant as the Azure subscription**.

### What to get back from IT

| Value | Where in the portal | Setting |
|---|---|---|
| Directory (tenant) ID | App registration → Overview | `invoice.entra.tenant-id` / `ENTRA_TENANT_ID` |
| Application (client) ID | App registration → Overview | `invoice.entra.client-id` / `ENTRA_CLIENT_ID` |
| Client secret **Value** (not the *Secret ID*) | Certificates & secrets. Shown **once**, when it is created | `invoice.entra.client-secret` / `ENTRA_CLIENT_SECRET` |

The tenant and client IDs are not secret. The client secret is: get it through a password manager or another secure
channel, never by plain email or chat, and never commit it.

---

## 4. Application settings

Defined in `invoice/src/main/resources/application.properties`:

```properties
invoice.entra.tenant-id=${ENTRA_TENANT_ID:}
invoice.entra.client-id=${ENTRA_CLIENT_ID:}
invoice.entra.client-secret=${ENTRA_CLIENT_SECRET:}
```

If any of them is empty, the application stops at startup with
`Sign-in with Microsoft Entra ID is not configured`.

| Where it runs | How the values are given |
|---|---|
| Your machine (IDE / Maven) | `invoice/application-local.properties` (ignored by git) |
| Docker on your machine | `-e ENTRA_TENANT_ID=... -e ENTRA_CLIENT_ID=... -e ENTRA_CLIENT_SECRET=...` |
| Azure App Service | Set by `infra/main.bicep`: tenant from the subscription, client ID from the `.bicepparam` file, secret as a Key Vault reference |

---

## 5. Local development

1. **Get the development app registration** from IT (section 3), with yourself assigned the **Administrator** role.
2. **Add the values** to `invoice/application-local.properties`:

   ```properties
   invoice.entra.tenant-id=<directory (tenant) id>
   invoice.entra.client-id=<application (client) id>
   invoice.entra.client-secret=<client secret value>
   ```

3. **Migrate the local database.** Migration `024-migration_entra_id_sign_in.sql` adds `app_user.entra_object_id`
   and makes `app_user.password` nullable. Without it the application does not start
   (`Schema validation: missing column [entra_object_id] in table [app_user]`). Run it with an account that can
   change the schema, not `invoice_app`:

   ```bash
   SQLCMDPASSWORD=... invoice/database/migrate.sh -S localhost -U sa -C
   # or with your Windows login:
   invoice/database/migrate.sh -S localhost -E -C
   ```

4. **Start the application** (`InvoiceApplication` in the IDE, or `./mvnw spring-boot:run` in `invoice/`, with
   `JAVA_HOME` on a JDK 21) and open `http://localhost:8081`.
5. **Sign in** with your company account. The first time, Microsoft may ask you to consent. Your existing
   `app_user` row is linked by email, or a new account is created.

To try the Docker image instead:

```bash
docker build -t invoice invoice
docker run -p 8080:8080 -e DB_URL=... -e DB_PASSWORD=... \
  -e ENTRA_TENANT_ID=... -e ENTRA_CLIENT_ID=... -e ENTRA_CLIENT_SECRET=... invoice
```

This needs the redirect URI `http://localhost:8080/login/oauth2/code/entra` in the development registration.

---

## 6. Azure environments (test, production)

For each environment:

1. **App registration and groups** (section 3): `Invoice Manager - test`, groups for Administrators and Members,
   assigned to the app roles.
2. **Client ID** in `infra/test.bicepparam` (or `infra/prod.bicepparam`):

   ```bicep
   param entraClientId = '<application (client) id>'
   ```

3. **Deploy the infrastructure** with the secret in an environment variable. Bicep stores it in the environment's
   Key Vault as `entra-client-secret`, and the App Service reads it from there (managed identity, role
   *Key Vault Secrets User*). Nobody needs to know it afterwards.

   ```bash
   export ENTRA_CLIENT_SECRET='<client secret of this environment>'
   az deployment group create -g rg-invoice-test -f infra/main.bicep -p infra/test.bicepparam \
     --query properties.outputs
   ```

4. **Add the redirect URI** `<appUrl>/login/oauth2/code/entra` to the registration. `appUrl` is one of the outputs.
   It is HTTPS: in the `prod` profile, `server.forward-headers-strategy=native` makes the application build the
   redirect URI from the address the browser used, not from the container's.
5. **Deploy the application.** The pipeline runs the database migrations (including 024) before deploying.
6. **Test:** sign in as an administrator and as a member. Check the audit log.

If you later use a **company domain** instead of `*.azurewebsites.net`, add its redirect URI to the registration too.

---

## 7. Managing access (day to day)

All access is managed in **Entra ID groups**, not in the application.

| To... | Do this |
|---|---|
| Give someone access | Add them to the environment's **Members** (or **Administrators**) group. Their account is created at their first sign-in |
| Make someone an administrator | Add them to the **Administrators** group. Effective at their next sign-in; their other sessions are closed |
| Remove someone's access | Remove them from both groups → `/login?norole` at their next sign-in. Their current session lasts until it expires: set them **INACTIVE** too to close it now |
| Block someone immediately | **Users** screen → status **INACTIVE**. Their open sessions are closed and they cannot sign in, whatever their roles in Entra ID |
| Someone leaves the company | Nothing to do in the application: once IT disables their Entra ID account, they cannot sign in |

The Users screen shows the name, email and role copied from Entra ID (read only). Users cannot be created or deleted
in the application; INACTIVE is the way to retire an account. An administrator cannot change their own status.

---

## 8. Renewing the client secret

A client secret **expires** (often after 6, 12 or 24 months). After that, **nobody can sign in**
(`AADSTS7000222` / `AADSTS7000215`). Put the expiry dates in a calendar.

**Azure environment**, before the expiry date:

1. App registration → Certificates & secrets → **New client secret**. Copy the value.
2. Store it in Key Vault:

   ```bash
   az keyvault secret set --vault-name <keyVaultName> -n entra-client-secret --value '<new secret>'
   ```

3. **Restart the App Service** (it reads Key Vault references at startup).
4. Check that sign-in works, then **delete the old secret** in the app registration.

**Your machine:** create a new secret in the development registration, then update
`invoice/application-local.properties`.

---

## 9. Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| Application stops at startup: `Sign-in with Microsoft Entra ID is not configured` | A setting is empty | Section 4 |
| Application stops at startup: `missing column [entra_object_id]` | Migration 024 not run | Section 5, step 3 |
| Microsoft: **AADSTS50011** (redirect URI mismatch) | The redirect URI registered is not exactly the one used (http vs https, port 8080 vs 8081, other domain) | Add the exact URI shown in the error to the registration |
| Microsoft: **AADSTS7000215** (invalid client secret) | The *Secret ID* was used instead of the *Value*, or a typo | Copy the **Value** (create a new secret if it is no longer shown) |
| Microsoft: **AADSTS7000222** (expired client secret) | The secret expired | Section 8 |
| Microsoft: **AADSTS50105** (user not assigned) | *Assignment required* = Yes and the user is in no assigned group | Add them to a group (section 7) |
| Microsoft: **AADSTS700016** (application not found) | Wrong client ID, or the registration is in another tenant | Check tenant and client IDs |
| `/login?norole` | Signed in, but no `ADMINISTRATOR` / `MEMBER` in the token | Assign a role; check the app role **values** are exactly those |
| `/login?unavailable` | The account is INACTIVE in the application | An administrator sets it ACTIVE on the Users screen |
| `/login?error` | The email belongs to another account linked to another Entra ID identity, a claim is missing, or the sign-in was cancelled | Check the audit log (the email is there) and the `app_user` rows with that email |
| `/login?expired` | The session was closed: status changed, or new role at sign-in | Sign in again |
| Email shown is `name@company.onmicrosoft.com` or similar | No `email` claim, so the sign-in name is used | Add the optional claim `email` on the ID token |
| Role change in Entra ID not visible | Roles are read only at sign-in | Sign out and sign in again |

To see what Microsoft actually sends, decode an ID token at <https://jwt.ms> (Microsoft's own decoder) and look at
`roles`, `oid`, `email`, `preferred_username`, `tid` and `aud`.

---

## 10. Where it is in the code

| File | Role |
|---|---|
| `invoice/src/main/java/sa/datamine/invoice/config/SecurityConfig.java` | Registration `entra` (endpoints, scopes, PKCE), URL rules, sessions, logout, CSP |
| `invoice/src/main/java/sa/datamine/invoice/security/EntraUserService.java` | Reads the token: email, `oid`, role; refusals |
| `invoice/src/main/java/sa/datamine/invoice/service/AppUserService.java` | `signIn`: finds, links or creates the account; status changes |
| `invoice/src/main/java/sa/datamine/invoice/security/CustomUserDetails.java` | The signed-in user (Entra ID identity + application account) |
| `invoice/src/main/java/sa/datamine/invoice/security/Audit*Handler.java` | Audit of successes, refusals and logouts |
| `invoice/src/main/java/sa/datamine/invoice/security/UserSessions.java` | Closes a user's sessions |
| `invoice/src/main/resources/templates/auth/login.html` | Login page and its messages |
| `invoice/src/main/resources/application.properties` | `invoice.entra.*` settings |
| `invoice/database/migrations/024-migration_entra_id_sign_in.sql` | `app_user.entra_object_id`, `password` nullable |
| `infra/main.bicep`, `infra/*.bicepparam` | Client ID, Key Vault secret, App Service settings |
| `invoice/src/test/java/sa/datamine/invoice/config/SecurityConfigTest.java` | Tests of the sign-in rules and access |

---

## 11. Developer guide: from email and password to Entra ID

This section is for developers who know the classic "email + password" sign-in and are new to Microsoft Entra ID. It
explains the ideas first (11.1 to 11.4), then sets up your machine step by step (11.5 to 11.8).

### 11.1 What you already know: email and password

Before this change, Invoice Manager worked like most web applications you have seen:

1. The login page had a form with **email** and **password**, posted to `/login`.
2. Spring Security (`formLogin`) loaded the user from `app_user` (`CustomUserDetailsService`) and compared the
   password with the **BCrypt hash** stored in `app_user.password` (`PasswordEncoder`).
3. If they matched, Spring created a **session** (the `JSESSIONID` cookie) and the user was signed in.
4. The application also had to handle everything around passwords itself: creating users with a first password,
   a "change password" page, blocking after too many failed attempts (`LoginAttemptService`), and so on.

The application was both the **door** and the **guard** who checks identities.

### 11.2 What changes with Entra ID

With Entra ID, the application **stops checking identities itself**. It delegates that job to Microsoft, which the
company already uses for Outlook, Teams, etc.

An analogy: before, the application was a club with its own guard and its own member list with passwords. Now, the
club trusts the **passport office** (Microsoft). The visitor goes to the passport office, proves who they are there
(password, MFA...), and comes back with a **signed passport** (the ID token). The club only checks that the stamp is
genuine and reads the name and the visa (the role) written in it.

| Topic | Before: email + password | Now: Entra ID |
|---|---|---|
| Who checks the password | The application (BCrypt hash in `app_user.password`) | Microsoft. The application never sees the password |
| Login page | A form with email and password | One button, **Log in with Microsoft** |
| Spring Security | `formLogin` + `UserDetailsService` + `PasswordEncoder` | `oauth2Login` + `EntraUserService` |
| Creating a user | An administrator, on the Users screen | Add the person to an Entra ID group; the account is created at their first sign-in |
| Role | Stored in `app_user`, changed on the Users screen | Comes from Entra ID (app roles), copied at each sign-in |
| Forgotten password, MFA, lockout | To build in the application (or nothing) | Handled by Microsoft and the company's IT policies |
| Someone leaves the company | Remember to deactivate them in the application | IT disables their Microsoft account: they cannot sign in anywhere |
| What the application stores to sign people in | Password hashes | **Nothing secret** about users. It only has its own client secret (see 11.3) |

What stays the same: after sign-in, it is still a normal Spring Security **session** with the `JSESSIONID` cookie,
the same `hasRole(...)` URL rules and the same `@AuthenticationPrincipal` / `sec:authorize` in the code and templates.

### 11.3 Vocabulary

You will meet these words in the Entra admin center and in the code. Take five minutes to read them, everything
else is easier after.

| Word | What it means | Analogy / example |
|---|---|---|
| **Microsoft Entra ID** | Microsoft's identity service (formerly *Azure Active Directory*, "Azure AD"). It holds the company's users, groups and passwords | The passport office |
| **Tenant** | The company's own space in Entra ID: all its users, groups and applications. Identified by the **tenant ID** (a GUID) | The country that issues the passports |
| **App registration** | The record in Entra ID that says "the application *Invoice Manager - dev* exists and may ask Microsoft to sign people in". We have one per environment | The club's entry in the passport office's register |
| **Client ID** (application ID) | The public identifier of the app registration. Not secret | The club's registration number |
| **Client secret** | The **application's own password**, used when the application talks to Microsoft directly (server to server). Never in the browser, never in git. It **expires** | The club's private key to the passport office |
| **Redirect URI** | The address Microsoft sends the user back to after signing in. Microsoft only redirects to the addresses listed in the app registration, so nobody can steal the sign-in by pointing it elsewhere | The only address where the passport may be delivered |
| **OAuth 2.0 / OpenID Connect (OIDC)** | The standard protocols behind "Sign in with Microsoft / Google / ...". OIDC is the sign-in part on top of OAuth 2.0 | The rules all passport offices follow |
| **Authorization code** | A short-lived, single-use ticket that Microsoft gives to the browser, which the application exchanges for the tokens | A collection slip |
| **PKCE** | An extra check so that a stolen authorization code is useless to anyone else | A code only the club knows, needed to use the slip |
| **ID token** | A **signed JWT** that says who the user is. The application checks its signature with Microsoft's public keys | The signed passport |
| **Claims** | The fields inside a token: `oid` (the user's unique id), `email`, `name`, `preferred_username`, `roles`, `tid` (tenant), `aud` (client ID it was made for), `iss` (who issued it), `exp` (expiry) | The lines written in the passport |
| **App roles** | Roles defined on the app registration (`ADMINISTRATOR`, `MEMBER`). When a user or group is assigned a role, it appears in the `roles` claim | The visa |
| **Enterprise application** (service principal) | The "copy" of the app registration that lives in the tenant. This is where users and groups are **assigned** and where *Assignment required* is set | The club's guest list at the passport office |
| **Scopes** | What the application asks for: here only `openid profile email`, i.e. "sign the user in and tell me their name and email" | What the visitor agrees to show |
| **Consent** | The screen where Microsoft asks the user (or an administrator, once for everybody) to agree to those scopes | "Do you agree to show your passport to this club?" |

Two things that confuse almost every beginner:

- The **app registration** and the **enterprise application** are two views of the same app. You configure the app
  (redirect URI, roles, secret) in *App registrations*, and you decide **who** may use it in *Enterprise applications*.
- The **client secret** is not a user's password. Users never see it. It proves to Microsoft that the server asking
  for tokens really is Invoice Manager.

### 11.4 What happens when you click "Log in with Microsoft"

```text
 Browser                         Invoice Manager (localhost:8081)            Microsoft Entra ID
    |                                        |                                        |
 1. | GET /invoices (no session)  ---------> |                                        |
    | <--------- 302 to /login               |                                        |
 2. | click "Log in with Microsoft"          |                                        |
    | GET /oauth2/authorization/entra -----> |                                        |
    | <--------- 302 to Microsoft (client ID, redirect URI, scopes, state, PKCE)      |
 3. | GET login.microsoftonline.com/<tenant>/oauth2/v2.0/authorize -----------------> |
    |        user types password, does MFA (on Microsoft's page, not ours)            |
    | <------------------------------------------- 302 to the redirect URI + code     |
 4. | GET /login/oauth2/code/entra?code=... ->|                                        |
 5. |                                        | POST /token (code + client ID + secret  |
    |                                        |   + PKCE verifier) --------------------> |
    |                                        | <------------------- ID token (signed)  |
 6. |                                        | check signature, issuer, audience, expiry
    |                                        | EntraUserService: email, oid, roles     |
    |                                        | AppUserService.signIn: find/link/create |
 7. | <--------- 302 to /invoices + JSESSIONID cookie                                  |
```

Compared with the password flow: steps 2 to 6 replace "POST /login with email and password, compare the BCrypt hash".
Steps 1 and 7 are the same as before.

In the code, you only wrote steps 6 and 7 yourself (`EntraUserService`, `AppUserService.signIn`, the audit
handlers). Spring Security's `oauth2Login` does steps 2 to 5 and the token checks, from the settings in
`SecurityConfig.clientRegistrationRepository`.

### 11.5 What you need before starting

- **JDK 21** (`JAVA_HOME` pointing to it; `java -version` on the PATH may be another version, the Maven wrapper uses
  `JAVA_HOME`).
- A local **SQL Server** with `db_invoice`, and `sqlcmd` (DEPLOYMENT_GUIDE.md, section 11).
- Your **company Microsoft account** (the one you use for Outlook / Teams).
- A **development app registration**: either IT creates it for you (11.6, option A), or you create it yourself if
  your account is allowed to (11.6, option B).

### 11.6 Step 1: get a development app registration

**Option A: ask IT (most common).** Send them the settings of section 3 for `Invoice Manager - dev`, with the redirect
URI `http://localhost:8081/login/oauth2/code/entra`, and ask them to assign **you** the **Administrator** role. They
send back the tenant ID, the client ID and the client secret (the secret through a secure channel). Then go to 11.7.

**Option B: create it yourself.** Open <https://entra.microsoft.com> and go to **Applications → App registrations**.
If **New registration** is greyed out or gives an access error, your company does not allow it: use option A.
Otherwise, follow these steps. The menu names below are those of the Entra admin center; the Azure portal
(*Microsoft Entra ID* blade) has the same pages.

1. **Register the application**
   1. **App registrations → New registration**.
   2. Name: `Invoice Manager - dev - <your name>`.
   3. Supported account types: **Accounts in this organizational directory only (single tenant)**.
   4. Redirect URI: select the platform **Web** and type `http://localhost:8081/login/oauth2/code/entra`.
      Check it character by character: `http` (not https), port `8081`, no slash at the end.
   5. Click **Register**.
2. **Copy the two IDs.** On the **Overview** page, copy:
   - **Directory (tenant) ID**,
   - **Application (client) ID**.
3. **Create the two app roles.** **App roles → Create app role**, twice:

   | Display name | Allowed member types | Value | Description |
   |---|---|---|---|
   | Administrator | Users/Groups | `ADMINISTRATOR` | Full access to Invoice Manager |
   | Member | Users/Groups | `MEMBER` | Day-to-day use of Invoice Manager |

   Keep *Do you want to enable this app role?* ticked. The **Value** is what the application reads: upper case,
   exactly as above. The display name is only for humans.
4. **Add the email to the ID token.** **Token configuration → Add optional claim** → token type **ID** → tick
   **email** → **Add**. If it asks to turn on the Microsoft Graph `email` permission, tick it and accept.
5. **Create the client secret.** **Certificates & secrets → Client secrets → New client secret**. Description
   `local dev`, expiry of your choice → **Add**. Copy the **Value** column **now**: it is shown only once. Do not copy
   the *Secret ID*, it is not the secret.
6. **Allow only assigned people, and assign yourself.** Go to **Applications → Enterprise applications**, remove the
   default filter if needed and open your application (same name).
   1. **Properties → Assignment required? → Yes → Save**.
   2. **Users and groups → Add user/group** → **Users**: select yourself → **Select a role**: **Administrator** →
      **Assign**.

   Assigning **groups** instead of users needs an Entra ID P1 or P2 licence; with a free tenant, assign users
   directly. If you cannot open this page or assign anyone, ask IT to do this step for you.

You now have the three values: tenant ID, client ID and client secret.

### 11.7 Steps 2 to 5: configure, migrate, run, sign in

**Step 2: put the values in `invoice/application-local.properties`.** This file is for your machine only and is
ignored by git (never `git add -f` it). Add, or fill in, these three lines:

```properties
invoice.entra.tenant-id=<directory (tenant) id>
invoice.entra.client-id=<application (client) id>
invoice.entra.client-secret=<client secret value>
```

**Step 3: migrate your local database.** The code expects the column `app_user.entra_object_id` (migration
`024-migration_entra_id_sign_in.sql`). Run the migrations with an account that may change the schema (not
`invoice_app`, which can only read and write data):

```bash
SQLCMDPASSWORD=<sa password> invoice/database/migrate.sh -S localhost -U sa -C
# or, with your Windows login if it is an administrator of the local SQL Server:
invoice/database/migrate.sh -S localhost -E -C
```

The script ends with `Database schema up to date (N migration(s) applied)`.

**Step 4: start the application** from the IDE (`InvoiceApplication`), or in a terminal:

```bash
cd invoice
./mvnw spring-boot:run
```

Wait for `Started InvoiceApplication`. If it stops instead, see section 9 (the first two lines are the usual
causes).

**Step 5: sign in.**

1. Open <http://localhost:8081>. You land on the login page.
2. Click **Log in with Microsoft**. You are now on Microsoft's page (look at the address bar:
   `login.microsoftonline.com`).
3. Choose or type your company account, then your password and MFA if asked. If you are already signed in to
   Microsoft in this browser, this step may be skipped entirely.
4. The first time, Microsoft may show **Permissions requested** ("Sign you in and read your profile"): **Accept**.
   If it says you need an administrator's approval, ask IT to *grant admin consent* on the app registration.
5. You are back on `localhost:8081`, signed in.

### 11.8 Step 6: check that it worked

- The navbar shows your name, and as an administrator you see the **Users** and **Audit logs** menus.
- **Audit logs**: a successful sign-in with your email.
- **Users**: your account, with your name, email and role copied from Entra ID.
- In the database, your row is linked to your Entra ID identity:

  ```sql
  SELECT id_user, email, entra_object_id FROM dbo.app_user WHERE email = '<your email>';
  ```

  `entra_object_id` is your `oid`: the same value as *Object ID* on your user page in Entra ID.

### 11.9 Everyday developer tasks

**Test as a Member.** In **Enterprise applications → your app → Users and groups**, change your assignment from
Administrator to Member (or remove it and add it again with the other role). Then log out of the application and
log in again: roles are only read at sign-in. Check that the Users and Audit logs menus disappear and that
`/users` gives an access denied page.

**Test "no role".** Remove your assignment and sign in again. If *Assignment required* is **Yes**, Microsoft refuses
you (`AADSTS50105`). If it is **No**, Microsoft lets you in but the token has no `roles`, and the application sends
you to `/login?norole`. Put your assignment back afterwards.

**Sign in as somebody else.** The application's **Log out** does not sign you out of Microsoft, so clicking
**Log in with Microsoft** again signs you straight back in as the same person. Use a **private / InPrivate window**
for the other account, or sign out of Microsoft at <https://login.microsoftonline.com/logout.srf>.

**See what is in the token.** Put a breakpoint in `EntraUserService.signIn` and run the application in debug mode;
when you sign in, look at `identity.getClaims()`: you will see `oid`, `email`, `name`, `roles`, `tid`, `aud`... To
follow the whole flow in the console, add temporarily to `application-local.properties`:

```properties
logging.level.org.springframework.security=DEBUG
```

Remove it afterwards: it is very verbose.

**Run the tests.** `SecurityConfigTest` and the `EntraUserService` tests do **not** call Microsoft: they build fake
identities with the claims they need. You can run `./mvnw test` without any Entra ID setup.

### 11.10 Beginner mistakes

| Mistake | What you see | Fix |
|---|---|---|
| Copied the *Secret ID* instead of the secret *Value* | `AADSTS7000215` after signing in | Create a new secret and copy its **Value** |
| Redirect URI not exactly the one used (`https`, port `8080`, slash at the end, `127.0.0.1` instead of `localhost`) | `AADSTS50011` on Microsoft's page | Make both identical. The error message shows the URI the application sent |
| App role **value** typed as `Administrator` or `admin` | `/login?norole` although you are assigned | The value must be exactly `ADMINISTRATOR` / `MEMBER` |
| Forgot to assign yourself in *Enterprise applications* | `AADSTS50105`, or `/login?norole` | Assign yourself a role (11.6, step 6) |
| Changed your role in Entra ID, nothing changes in the application | Old menus still there | Log out and log in again |
| Expected **Log out** to show Microsoft's login page | You are signed straight back in | Normal: use a private window to change account |
| Ran the migration as `invoice_app` | Permission error from `sqlcmd` | Use `sa` or your Windows administrator login |
| `java -version` says 1.8 | Maven fails to compile | Point `JAVA_HOME` to JDK 21 |
| Pasted the client secret in a chat, a ticket or a commit | Nothing (yet) | Delete that secret in the app registration and create a new one |
