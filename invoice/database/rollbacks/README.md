# Rollbacks

One script per migration: `NNN-rollback_<name>.sql` undoes `migrations/NNN-migration_<name>.sql`.

- **Newest first.** Each rollback expects the database as its migration left it. To undo 015, run the rollbacks of
  the last migration down to 016 first, then 015.
- **By hand, as an administrator of the database.** `migrate.sh` never runs them:
  `sqlcmd <connection options> -d db_invoice -b -i database/rollbacks/NNN-rollback_<name>.sql`
- **Back up first**, or note the time for a point-in-time restore (DEPLOYMENT_GUIDE.md, Rollback). Some rollbacks
  lose data (see the table below).
- **They stop rather than guess.** If a rollback would break a rule the older schema had (a NULL in a column that was
  required, a reference row still in use), it lists the rows concerned and stops without changing anything.
- **Safe to run again**, also after a run that stopped.
- **The record in `dbo.schema_migration` is removed.** For 024 and later, the next run of `migrate.sh` applies the
  migration again. Deploy the previous version of the application, which does not include it. Migrations 000 to 023
  are at or below `BASELINE`, so `migrate.sh` records them again without running them. To apply one of them again,
  run its migration file by hand.
- 000 to 011 work on the former "spreadsheet" schema, as their migrations do (see `staging/init.sql`).

| Rollback | What is lost or cannot be restored                                                                      |
|----------|---------------------------------------------------------------------------------------------------------|
| 000      | Every table of the initial schema, with all its data                                                    |
| 001      | The creation dates of the spreadsheets                                                                  |
| 005      | The billing addresses and account numbers of the clients                                                |
| 007      | The role of each user                                                                                   |
| 008      | The status of each user and its history                                                                 |
| 009      | The audit log                                                                                           |
| 011      | The former account numbers of the ten demo clients are not known: they keep CID001...                   |
| 013      | The status, invoice date and status history of each GP invoice                                          |
| 014      | Nothing is restored: the definition of the GP invoice categories is not in the repository               |
| 015      | The WHT amounts. The former invoice ids are not known: each payment gets `PAYMENT-<id_payment>`          |
| 018      | The links between payments                                                                              |
| 022      | The links between clients                                                                               |
| 024      | The link between each account and its Entra ID person (it is made again by email at the next sign-in)  |
