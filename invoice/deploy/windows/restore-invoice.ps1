<#
.SYNOPSIS
    Restores the Invoice Manager database (and, optionally, the attachments) from a backup made by backup-invoice.ps1.

.DESCRIPTION
    1. stops the application service;
    2. saves the CURRENT database first (pre-restore_<date>.bak in <DataDir>\backups\db), so that a wrong restore can
       be undone; skipped with a warning when it is not possible (damaged or missing database);
    3. RESTORE DATABASE ... WITH REPLACE from -BackupFile (the current data is replaced);
    4. connects the database user invoice_app to the login of the same name (a restore on another PC leaves them
       unlinked, and the application could not log in);
    5. with -UploadsFrom: copies the attachments of the backup (backups\uploads, or the second copy) back to
       <DataDir>\uploads. Files that already exist are kept, none is deleted;
    6. starts the service and waits for the login page.

    SQL Server reads the .bak file itself with its own service account: put it in a folder it can read (the backups
    folder of this PC is fine; a user's Desktop or Documents folder is not).

    On a NEW PC: run setup-database.ps1 and install-invoice.ps1 first (they create the login, the configuration and
    the service), then this script. The new PC has a new database password: nothing to copy from the old one.

.EXAMPLE
    .\restore-invoice.ps1 -BackupFile C:\ProgramData\InvoiceManager\backups\db\db_invoice_20260101_123000.bak

.EXAMPLE
    # New PC, with the second copy of the backups on a share:
    .\restore-invoice.ps1 -BackupFile '\\server\backups\InvoiceManager\db\db_invoice_20260101_123000.bak' `
        -UploadsFrom '\\server\backups\InvoiceManager\uploads'
#>
#Requires -RunAsAdministrator
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $BackupFile,

    # Attachments to copy back (folder of the backup copy).
    [string] $UploadsFrom,

    # SQL Server instance on this PC: "." (default instance) or ".\SQLEXPRESS". Found by itself when not given.
    [string] $SqlInstance,

    [ValidatePattern('^[A-Za-z0-9_]+$')]
    [string] $Database = 'db_invoice',

    [string] $DataDir = (Join-Path $env:ProgramData 'InvoiceManager'),
    [string] $ServiceName = 'InvoiceTomcat',

    # No question before replacing the data.
    [switch] $Yes
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Write-Step([string] $Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Resolve-SqlInstance {
    if ($SqlInstance) {
        return $SqlInstance
    }
    $service = Get-Service -Name 'MSSQLSERVER', 'MSSQL$*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $service) {
        throw 'No SQL Server on this PC. Run setup-database.ps1 first (or give -SqlInstance).'
    }
    if ($service.Name -eq 'MSSQLSERVER') {
        return '.'
    }
    return '.\' + $service.Name.Substring('MSSQL$'.Length)
}

function Invoke-Sql([string] $Instance, [string] $Sql, [hashtable] $Parameters = @{}, [string] $InDatabase = 'master') {
    $connection = New-Object System.Data.SqlClient.SqlConnection "Server=$Instance;Database=$InDatabase;Integrated Security=SSPI;Application Name=Invoice restore"
    $connection.Open()
    try {
        $command = $connection.CreateCommand()
        $command.CommandText = $Sql
        $command.CommandTimeout = 0
        foreach ($key in $Parameters.Keys) {
            [void] $command.Parameters.AddWithValue($key, $Parameters[$key])
        }
        return $command.ExecuteScalar()
    } finally {
        $connection.Dispose()
    }
}

if (-not (Test-Path $BackupFile)) {
    throw "Backup file not found: $BackupFile"
}
$bak = (Resolve-Path $BackupFile).Path
$instance = Resolve-SqlInstance

if (-not $Yes) {
    Write-Host "The data of $Database on this PC will be REPLACED by the backup $bak." -ForegroundColor Yellow
    if ((Read-Host 'Type YES to continue') -ne 'YES') {
        Write-Host 'Cancelled: nothing was changed.'
        exit 1
    }
}

$service = Get-Service -Name $ServiceName -ErrorAction SilentlyContinue
if ($null -ne $service -and $service.Status -ne 'Stopped') {
    Write-Step 'Stopping the application'
    Stop-Service -Name $ServiceName -Force
    $service.WaitForStatus('Stopped', (New-TimeSpan -Seconds 90))
}

# Safety copy of what is there now.
$dbBackupDir = Join-Path $DataDir 'backups\db'
if ((Invoke-Sql $instance 'SELECT CASE WHEN DB_ID(@db) IS NULL THEN 0 ELSE 1 END' @{ '@db' = $Database }) -eq 1) {
    if (Test-Path $dbBackupDir) {
        $safety = Join-Path $dbBackupDir ("pre-restore_$(Get-Date -Format 'yyyyMMdd_HHmmss').bak")
        try {
            Write-Step "Saving the current database first: $safety"
            [void] (Invoke-Sql $instance 'BACKUP DATABASE @db TO DISK = @file WITH CHECKSUM, INIT' @{ '@db' = $Database; '@file' = $safety })
        } catch {
            Write-Warning "The current database could not be saved ($($_.Exception.Message)). Continuing."
        }
    } else {
        Write-Warning "No folder ${dbBackupDir}: the current database is not saved before the restore."
    }
    [void] (Invoke-Sql $instance "ALTER DATABASE [$Database] SET SINGLE_USER WITH ROLLBACK IMMEDIATE")
}

Write-Step "Restoring $Database from $bak"
try {
    [void] (Invoke-Sql $instance "RESTORE DATABASE [$Database] FROM DISK = @file WITH REPLACE, CHECKSUM, RECOVERY" @{ '@file' = $bak })
} finally {
    if ((Invoke-Sql $instance 'SELECT CASE WHEN DB_ID(@db) IS NULL THEN 0 ELSE 1 END' @{ '@db' = $Database }) -eq 1) {
        [void] (Invoke-Sql $instance "ALTER DATABASE [$Database] SET MULTI_USER")
    }
}

Write-Step 'Connecting the database user invoice_app to its login'
$linked = Invoke-Sql $instance @'
IF SUSER_ID(N'invoice_app') IS NULL RETURN;
IF EXISTS (SELECT 1 FROM sys.database_principals WHERE name = N'invoice_app')
BEGIN
    ALTER USER [invoice_app] WITH LOGIN = [invoice_app];
    SELECT 1;
END
'@ @{} $Database
if ($linked -ne 1) {
    Write-Warning 'The login or the database user invoice_app is missing: run setup-database.ps1, which creates them.'
}

if ($UploadsFrom) {
    Write-Step "Copying the attachments from $UploadsFrom"
    $target = Join-Path $DataDir 'uploads'
    New-Item -ItemType Directory -Force -Path $target | Out-Null
    & robocopy.exe $UploadsFrom $target /E /COPY:DAT /XJ /R:2 /W:5 /NP /NFL /NDL /NJH /NJS | Out-Null
    if ($LASTEXITCODE -ge 8) {
        throw "Copy of the attachments failed (robocopy code $LASTEXITCODE)."
    }
} else {
    Write-Warning 'No -UploadsFrom: the attachments are not restored (fine if they are still on this PC).'
}

if ($null -ne $service) {
    Write-Step 'Starting the application'
    Start-Service -Name $ServiceName
    $deadline = (Get-Date).AddMinutes(4)
    $ready = $false
    while ((Get-Date) -lt $deadline -and -not $ready) {
        try {
            $url = 'http://localhost:8080/invoice/login'
            $ready = (Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 10).StatusCode -eq 200
        } catch {
            Start-Sleep -Seconds 5
        }
    }
    if (-not $ready) {
        Write-Warning 'The login page did not answer within 4 minutes (is the port or context path different? see the Tomcat logs).'
    }
}
Write-Host ''
Write-Host 'Restore finished.' -ForegroundColor Green
