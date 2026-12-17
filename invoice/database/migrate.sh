#!/usr/bin/env bash
# Brings db_invoice to the schema of this version of the code. Run by the pipeline before each deployment (test, then
# production), with an account that may change the schema (never invoice_app, which only reads and writes data).
#
#   database/migrate.sh <sqlcmd connection options>
#     Azure SQL (Entra ID, after "az login"):  database/migrate.sh -S <server>.database.windows.net --authentication-method ActiveDirectoryDefault
#     Local or CI SQL Server:                   SQLCMDPASSWORD=... database/migrate.sh -S localhost -U sa -C
#
# 1. Empty database: staging/table.sql (schema of the current code) then staging/data.sql (reference data).
# 1. Empty database: staging/table.sql (the whole schema) then staging/data.sql (reference data).
# 2. dbo.schema_migration lists the migrations applied. Migrations 000 to 023 are already in table.sql: they are only
#    recorded. Each later migration (numbered file in migrations/) is applied once, in order, then recorded. table.sql
#    also holds the later ones: they are safe to run again, so on a new database they find nothing to do. Never raise
#    BASELINE: a database that has not run a migration yet would then record it without running it.
# A failing script stops everything (exit code 1): the deployment does not happen.
#
# A migration cannot be undone by the pipeline: write it so that the previous version of the application still works
# on the new schema (add columns or tables first, remove them in a later release). Otherwise, restore the database to
# a point in time before the release (DEPLOYMENT_GUIDE.md, Rollback).
set -euo pipefail

BASELINE=23
cd "$(dirname "$0")"

sql() {
    sqlcmd "$@" -d db_invoice -b -h -1 -W
}

scalar() {
    local query="$1"
    shift
    sql "$@" -Q "SET NOCOUNT ON; $query" | tr -d '[:space:]'
}

if [ "$(scalar "SELECT CASE WHEN OBJECT_ID(N'dbo.payment', N'U') IS NULL THEN 0 ELSE 1 END" "$@")" = 0 ]; then
    echo "Empty database: creating the schema and the reference data"
    sql "$@" -i staging/table.sql
    sql "$@" -i staging/data.sql
fi

sql "$@" -Q "SET NOCOUNT ON;
IF OBJECT_ID(N'dbo.schema_migration', N'U') IS NULL
    CREATE TABLE dbo.schema_migration (
        file_name  NVARCHAR(200) NOT NULL CONSTRAINT PK_schema_migration PRIMARY KEY,
        applied_at DATETIME2(0)  NOT NULL CONSTRAINT DF_schema_migration_applied_at DEFAULT (SYSDATETIME()),
        note       NVARCHAR(100) NULL
    );"

applied=0
for file in $(ls migrations | grep -E '^[0-9]+-.*\.sql$' | sort -n); do
    number=$((10#${file%%-*}))
    done_already=$(scalar "SELECT COUNT(*) FROM dbo.schema_migration WHERE file_name = N'$file'" "$@")
    if [ "$done_already" != 0 ]; then
        continue
    fi
    if [ "$number" -le "$BASELINE" ]; then
        sql "$@" -Q "INSERT INTO dbo.schema_migration (file_name, note) VALUES (N'$file', N'included in table.sql')"
        continue
    fi
    echo "Applying $file"
    sql "$@" -i "migrations/$file"
    sql "$@" -Q "INSERT INTO dbo.schema_migration (file_name) VALUES (N'$file')"
    applied=$((applied + 1))
done
echo "Database schema up to date ($applied migration(s) applied)"
