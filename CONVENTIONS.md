# Invoice Manager - conventions

The rules every sprint follows, so that the application stays standard, readable and easy to extend.
When a new case does not fit, extend the rule here first, then write the code.

## 1. Messages to the user

### Where a message goes

| Situation | Channel | How |
|---|---|---|
| An action that changes data and cannot be simply undone (delete, validate, deactivate, unlink) | **Confirmation dialog**, before the action | `data-confirm="Question? Consequence."` on the `<form>`; `app.js` opens the dialog of the application |
| The user must enter or review something without leaving the page (new GP invoice, link preview) | **Form dialog** (`<dialog class="dialog">`) | `data-dialog-open="id"`; its errors are shown **inside** the dialog |
| The result of an action (after the redirect) | **Page message**, under the page header | `Flash.success(...)` / `Flash.error(...)`, shown by `fragments/messages :: flash` |
| A form refused as a whole | **Page message** above the fields (`.form-alerts`) | `Flash.error(model, ...)`, the form is shown again with what was typed |
| A refusal about one field (email already used, own role) | **Field error**, under the field | `throw new FieldException("field", "...")`, then `result.rejectValue(...)` |
| A state of the record that needs attention (NOT RESOLVED, no invoice amount) | **Banner** in the page, at the place concerned | `<div class="alert alert-warning">` (or `alert-info`) |
| The page itself cannot be shown (record not found, access denied, bug) | **Error page** | `NotFoundException` gives the 404 page with its reason; other errors use `templates/error/*.html` |

Never `window.alert` or `window.confirm`. Never a technical text (exception class, SQL, "Failed to fetch") on screen.

### Kinds and colours

One look per kind, from the status scale of `app.css`. The colour is on the border, a tint and the icon (added by the
CSS, never written in the template); the text stays in ink, so a message never relies on colour alone.

| Kind | Class | Colour | Icon | Use |
|---|---|---|---|---|
| Success | `alert-success` | `--status-done` (green) | check | what was done |
| Info | `alert-info` | `--status-progress` (#608BA6) | i | what is good to know, nothing to do |
| Warning | `alert-warning` | `--status-waiting` (yellow) | triangle | done or possible, but needs attention |
| Error | `alert-danger` | `--status-problem` (red) | cross | refused or failed: nothing was changed |

A confirmation of a destructive action has a red button: it comes from the clicked button (`.btn-delete`).

### How a message is written

English, full sentences ending with a period, the subject named as on the screen with its identifier.

| Kind | Format | Example |
|---|---|---|
| Refusal | `Subject cannot be done: reason. What to do.` | `Client Acme cannot be deleted: it is used by payments. Delete these payments or give them another client first.` |
| Failure (server, network) | `Subject could not be done: reason. What to do.` | `The GP invoice could not be created: the server did not answer. Reload the page and try again.` |
| Field rule | `Field is required.` / `Field must ...` / `Field cannot exceed N characters.` | `Amount received must have at most 16 digits and 2 decimals.` |
| Value of a list that no longer exists | `Field not found: choose a ... in the list.` | `Client not found: choose a client in the list.` |
| Record not found | `Subject not found: it does not exist or has been deleted.` | written by `NotFoundException` |
| Success | `Subject identifier done.` | `GP invoice S005 validated.` |
| Warning banner | `State: reason. What to do.` | `Matching blocked: this payment has no invoice amount yet, so the status stays NOT MATCHED. Edit the payment to enter it.` |
| Confirmation | `Verb subject identifier? Consequence.` | `Delete payment ACC-1001 · 2026-11-03? Its GP invoice links, history and attachments are deleted too.` |

### In the code

- **Services** check every rule, even when the screen already prevents it, and throw:
  - `BusinessException` for a refusal or a failure the user can act on (its message is shown as it is);
  - `FieldException` when the refusal belongs to one field of a form;
  - `NotFoundException("Payment")` when the record of the page or of the action does not exist.
  Any other exception is a bug: the user only sees the generic 500 page, the details stay in the logs.
- **Controllers** catch `BusinessException` and call `Flash`; they never decide a field or a message from the text
  of an exception. What they do not catch is handled by `GlobalExceptionHandler` (404 or 400 page with the reason).
- **Templates** show page messages with `<th:block th:replace="~{fragments/messages :: flash}"></th:block>` and error
  pages with `fragments/messages :: errorPage(...)`.
- **JavaScript** shows its errors in the alert of the page or of the dialog, with the failure format.

## 2. Screens

- Text in English; statuses in capitals with their badge (`data-status`); links to a list say `Open ...`.
- Styles only in `static/css/app.css`, with the tokens of `:root` (palette `#608BA6`, `#313030`, `#F3F3F3`,
  `#FFFFFF`, status scale); no `<style>` and no colour in a template.
- Behaviour only in `static/js/app.js`, attached by `data-*` attributes; no inline script except page-only logic.
- Choosing **one** record while filling a form (a GP invoice...): a search box with suggestions (`data-combobox`)
  that shows the choice in the box; a **filter** on a list uses the searchable multi-select instead.
- Lists: filters on one row above the table, active filters as chips, pagination, sort by column (`data-sortable`),
  a click on a row opens it.
- Numbers: amounts `1,234,567.89`, counts `1,234`; dates `yyyy-MM-dd`, without the time.
- Dashboard: one chart per question, a table view for every chart, the status colours only for statuses.

## 3. Data and code

- A field left empty is stored as `NULL`, never as `0` or `""`.
- A change of the database is a new idempotent script in `database/migrations` (and `staging/table.sql`).
- No dead code: no unused method, field, import, CSS class or model attribute.
- Shared logic is written once (queries in repositories, rules in services, markup in fragments).
