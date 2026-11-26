<#
.SYNOPSIS
    Daily backup of Invoice Manager on a Windows PC: the SQL Server database, the attachments and the configuration.
    With -Register, installs it as a scheduled task that runs every day.

.DESCRIPTION
    A backup run:
      1. BACKUP DATABASE db_invoice to <DataDir>\backups\db\db_invoice_<date>.bak, WITH CHECKSUM (SQL Server checks
         every page while writing; a damaged page stops the backup). The application keeps running meanwhile;
      2. copies the new attachments to <DataDir>\backups\uploads. The copy only adds files, it never deletes any:
         an attachment is never changed after upload (random file name), so this folder holds every attachment of
         every backup, and any .bak can be restored with it;
      2b. checks the .bak with RESTORE VERIFYONLY. The configuration file is never copied (it holds the database
         password; setup-database.ps1 rebuilds it with a new password on a new PC);
      4. with -CopyTo (recommended): copies the same to another place (network share, external disk, synced folder),
         because a backup on the same disk is lost with the disk. The .bak files are NOT encrypted: use a protected
         share or an encrypted (BitLocker) disk, they contain the financial data;
      5. deletes the .bak files older than -RetentionDays (the latest one is always kept);
      6. writes <DataDir>\backups\backup.log, and ends with exit code 1 on any error (shown as "Last Run Result"
         of the scheduled task).

    -Register (once, as administrator, after install-invoice.ps1):
      - copies this script to <Program Files>\InvoiceManager\backup (only administrators can change it: the task
        runs it as SYSTEM);
      - lets SYSTEM back up the database (db_backupoperator role in db_invoice, nothing more);
      - lets SQL Server write the .bak files in <DataDir>\backups\db. The backups folder is readable by
        administrators, SYSTEM and SQL Server only (not by Tomcat nor by the users);
      - creates the scheduled task "Invoice Manager - daily backup": every day at -At, run as soon as possible when
        the PC was off at that time, retried 3 times;
      - runs it once and shows the result.

.EXAMPLE
    # Install the daily backup at 12:30, with a copy on a network share (as administrator):
    powershell -ExecutionPolicy Bypass -File .\backup-invoice.ps1 -Register -CopyTo '\\server\backups\InvoiceManager'

.EXAMPLE
    # One backup now, by hand (as administrator):
    powershell -ExecutionPolicy Bypass -File "C:\Program Files\InvoiceManager\backup\backup-invoice.ps1"

.NOTES
    Restore: use restore-invoice.ps1 (same folder), as administrator:
        .\restore-invoice.ps1 -BackupFile C:\ProgramData\InvoiceManager\backups\db\db_invoice_<date>.bak
    On a NEW PC: run setup-database.ps1 and install-invoice.ps1 first (same folders), then restore-invoice.ps1
    (give -UploadsFrom with the copy of the attachments).
    Test a restore on another PC or VM from time to time: a backup never restored is not a backup.

    Remove the daily backup:
        Unregister-ScheduledTask -TaskName 'Invoice Manager - daily backup' -Confirm:$false
#>
[CmdletBinding()]
param(
    # Installs the scheduled task (as administrator).
    [switch] $Register,

    # Time of the daily backup (24 h). When the PC is off at that time, the backup runs at the next start.
    [string] $At = '12:30',

    # Second copy, outside this PC's disk: network share, external disk, synced folder. Strongly recommended.
    [string] $CopyTo,

    # .bak files kept (days). The attachments are kept for good (they are needed by every .bak).
    [ValidateRange(1, 3650)]
    [int] $RetentionDays = 30,

    # SQL Server instance on this PC: "." (default instance) or ".\SQLEXPRESS". Found by itself when not given.
    [string] $SqlInstance,

    [ValidatePattern('^[A-Za-z0-9_]+$')]
    [string] $Database = 'db_invoice',

    [string] $DataDir = (Join-Path $env:ProgramData 'InvoiceManager')
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$TaskName = 'Invoice Manager - daily backup'
$BackupDir = Join-Path $DataDir 'backups'
$DbBackupDir = Join-Path $BackupDir 'db'
$LogFile = Join-Path $BackupDir 'backup.log'
$InstalledScript = Join-Path $env:ProgramFiles 'InvoiceManager\backup\backup-invoice.ps1'

function Write-Log([string] $Message, [string] $Level = 'INFO') {
    $line = '{0} {1,-5} {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    if ($Level -eq 'ERROR') {
        Write-Host $line -ForegroundColor Red
    } else {
        Write-Host $line
    }
    if (Test-Path $BackupDir) {
        Add-Content -Path $LogFile -Value $line -Encoding UTF8
    }
}

function Test-Administrator {
    $principal = New-Object Security.Principal.WindowsPrincipal ([Security.Principal.WindowsIdentity]::GetCurrent())
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Get-AccountName([string] $Sid) {
    # Local name of a well-known account ("NT AUTHORITY\SYSTEM", "AUTORITE NT\Systeme", ...).
    return (New-Object Security.Principal.SecurityIdentifier $Sid).Translate([Security.Principal.NTAccount]).Value
}

function Resolve-SqlInstance {
    if ($SqlInstance) {
        return $SqlInstance
    }
    $service = Get-Service -Name 'MSSQLSERVER', 'MSSQL$*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $service) {
        throw 'No SQL Server on this PC. This script backs up a local SQL Server only (give -SqlInstance otherwise).'
    }
    if ($service.Name -eq 'MSSQLSERVER') {
        return '.'
    }
    return '.\' + $service.Name.Substring('MSSQL$'.Length)
}

function Get-SqlServiceName([string] $Instance) {
    $name = ($Instance -split '\\', 2)
    if ($name.Count -eq 1) {
        return 'MSSQLSERVER'
    }
    return 'MSSQL$' + $name[1]
}

function Invoke-Sql([string] $Instance, [string] $Sql, [hashtable] $Parameters = @{}, [string] $InDatabase = 'master') {
    $connection = New-Object System.Data.SqlClient.SqlConnection "Server=$Instance;Database=$InDatabase;Integrated Security=SSPI;Application Name=Invoice backup"
    $connection.Open()
    try {
        $command = $connection.CreateCommand()
        $command.CommandText = $Sql
        $command.CommandTimeout = 0
        foreach ($key in $Parameters.Keys) {
            [void] $command.Parameters.AddWithValue($key, $Parameters[$key])
        }
        [void] $command.ExecuteNonQuery()
    } finally {
        $connection.Dispose()
    }
}

function Invoke-Robocopy([string] $Source, [string] $Destination) {
    # /E: subfolders; no /MIR: files deleted from the source are kept in the backup.
    & robocopy.exe $Source $Destination /E /COPY:DAT /XJ /R:2 /W:5 /NP /NFL /NDL /NJH /NJS | Out-Null
    if ($LASTEXITCODE -ge 8) {
        throw "Copy of $Source to $Destination failed (robocopy code $LASTEXITCODE)."
    }
}

function Remove-OldBackups([string] $Folder) {
    $files = @(Get-ChildItem -Path $Folder -Filter "${Database}_*.bak" -File | Sort-Object LastWriteTime -Descending)
    $limit = (Get-Date).AddDays(-$RetentionDays)
    foreach ($file in ($files | Select-Object -Skip 1)) {
        if ($file.LastWriteTime -lt $limit) {
            Remove-Item $file.FullName -Force
            Write-Log "Deleted (older than $RetentionDays days): $($file.FullName)"
        }
    }
}

function Invoke-Backup {
    $instance = Resolve-SqlInstance
    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
    $bak = Join-Path $DbBackupDir "${Database}_$stamp.bak"
    Write-Log "Backup started (SQL Server $instance, database $Database)"

    # 1. Database. The names are parameters: nothing is pasted into the SQL text.
    Invoke-Sql $instance 'BACKUP DATABASE @database TO DISK = @file WITH CHECKSUM, INIT, NAME = @name' @{
        '@database' = $Database
        '@file' = $bak
        '@name' = "Invoice Manager $stamp"
    }
    $size = [math]::Round((Get-Item $bak).Length / 1MB, 1)
    Write-Log "Database saved: $bak ($size MB)"

    # The file must be readable by SQL Server, or it is not a backup.
    try {
        Invoke-Sql $instance 'RESTORE VERIFYONLY FROM DISK = @file WITH CHECKSUM' @{ '@file' = $bak }
        Write-Log 'Backup verified (RESTORE VERIFYONLY)'
    } catch {
        if ($_.Exception.Message -match 'permission') {
            # SYSTEM only has db_backupoperator (on purpose): SQL Server may refuse RESTORE VERIFYONLY to it.
            # BACKUP ... WITH CHECKSUM has already checked every page while writing.
            Write-Log 'RESTORE VERIFYONLY not allowed for this account: only the BACKUP checksum was checked' 'WARN'
        } else {
            throw
        }
    }

    # 2. Attachments. The configuration file is NOT copied: it holds the database password, and it is rebuilt by
    # setup-database.ps1 (new random password) when the database is restored on another PC.
    $uploads = Join-Path $DataDir 'uploads'
    if (Test-Path $uploads) {
        Invoke-Robocopy $uploads (Join-Path $BackupDir 'uploads')
        Write-Log 'Attachments copied'
    } else {
        Write-Log "No attachment folder ($uploads)" 'WARN'
    }

    # 3. Second copy.
    if ($CopyTo) {
        $copyDb = Join-Path $CopyTo 'db'
        New-Item -ItemType Directory -Force -Path $copyDb | Out-Null
        Copy-Item -Path $bak -Destination $copyDb
        if (Test-Path $uploads) {
            Invoke-Robocopy $uploads (Join-Path $CopyTo 'uploads')
        }
        Remove-OldBackups $copyDb
        Write-Log "Second copy done: $CopyTo"
    } else {
        Write-Log 'No second copy (-CopyTo): this backup is lost if the disk of this PC fails' 'WARN'
    }

    # 5. Retention.
    Remove-OldBackups $DbBackupDir

    $free = (Get-PSDrive -Name ($DbBackupDir.Substring(0, 1))).Free
    if ($free -lt 2GB) {
        Write-Log ('Little free space left on the backup disk: {0:N1} GB' -f ($free / 1GB)) 'WARN'
    }
    Write-Log 'Backup finished'
}

function Register-Backup {
    if (-not (Test-Administrator)) {
        throw '-Register must be run as administrator.'
    }
    if (-not (Test-Path $DataDir)) {
        throw "$DataDir does not exist: run install-invoice.ps1 first."
    }
    $instance = Resolve-SqlInstance
    $sqlService = Get-SqlServiceName $instance
    $sqlAccount = (Get-CimInstance Win32_Service -Filter "Name='$sqlService'").StartName
    $system = Get-AccountName 'S-1-5-18'

    Write-Host "==> Backup folder $BackupDir (administrators, SYSTEM and SQL Server only)" -ForegroundColor Cyan
    New-Item -ItemType Directory -Force -Path $DbBackupDir | Out-Null
    & icacls.exe $BackupDir /inheritance:r /grant:r '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' /Q | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Setting the rights of $BackupDir failed." }
    if ($sqlAccount -and $sqlAccount -ne 'LocalSystem') {
        # SQL Server writes the .bak files itself, with its own service account.
        & icacls.exe $DbBackupDir /grant "${sqlAccount}:(OI)(CI)M" /Q | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Giving SQL Server ($sqlAccount) the right to write in $DbBackupDir failed." }
    }

    Write-Host "==> SYSTEM may back up $Database (role db_backupoperator, nothing more)" -ForegroundColor Cyan
    # The account name is a parameter; QUOTENAME builds the identifiers on the server side.
    Invoke-Sql $instance @'
IF SUSER_ID(@login) IS NULL
BEGIN
    DECLARE @create NVARCHAR(400) = N'CREATE LOGIN ' + QUOTENAME(@login) + N' FROM WINDOWS';
    EXEC (@create);
END;
'@ @{ '@login' = $system }
    Invoke-Sql $instance @'
DECLARE @user SYSNAME = (SELECT name FROM sys.database_principals WHERE sid = SUSER_SID(@login));
DECLARE @sql NVARCHAR(600);
IF @user IS NULL
BEGIN
    SET @user = @login;
    SET @sql = N'CREATE USER ' + QUOTENAME(@user) + N' FOR LOGIN ' + QUOTENAME(@login);
    EXEC (@sql);
END;
IF IS_ROLEMEMBER(N'db_backupoperator', @user) = 0
BEGIN
    SET @sql = N'ALTER ROLE [db_backupoperator] ADD MEMBER ' + QUOTENAME(@user);
    EXEC (@sql);
END;
'@ @{ '@login' = $system } $Database

    Write-Host "==> Script copied to $InstalledScript" -ForegroundColor Cyan
    New-Item -ItemType Directory -Force -Path (Split-Path $InstalledScript) | Out-Null
    if ((Resolve-Path $PSCommandPath).Path -ne $InstalledScript) {
        Copy-Item -Path $PSCommandPath -Destination $InstalledScript -Force
    }

    $arguments = "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$InstalledScript`" -RetentionDays $RetentionDays -Database $Database -DataDir `"$DataDir`""
    if ($SqlInstance) { $arguments += " -SqlInstance `"$SqlInstance`"" }
    if ($CopyTo) { $arguments += " -CopyTo `"$CopyTo`"" }

    Write-Host "==> Scheduled task '$TaskName': every day at $At" -ForegroundColor Cyan
    $action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument $arguments
    $trigger = New-ScheduledTaskTrigger -Daily -At $At
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
        -ExecutionTimeLimit (New-TimeSpan -Hours 2) -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 30) `
        -MultipleInstances IgnoreNew
    $principal = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
    Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
        -Principal $principal -Description 'Backup of the Invoice Manager database, attachments and configuration.' `
        -Force | Out-Null

    Write-Host '==> First backup (test of the task)' -ForegroundColor Cyan
    Start-ScheduledTask -TaskName $TaskName
    $deadline = (Get-Date).AddMinutes(10)
    do {
        Start-Sleep -Seconds 3
        $state = (Get-ScheduledTask -TaskName $TaskName).State
    } while ($state -eq 'Running' -and (Get-Date) -lt $deadline)
    $result = (Get-ScheduledTaskInfo -TaskName $TaskName).LastTaskResult
    if (Test-Path $LogFile) {
        Get-Content $LogFile -Tail 12
    }
    if ($result -ne 0) {
        throw "The first backup failed (result $result). See $LogFile."
    }
    Write-Host ''
    Write-Host "Daily backup installed: every day at $At, files in $BackupDir$(if ($CopyTo) { " and $CopyTo" })." -ForegroundColor Green
}

# ---------------------------------------------------------------------------------------------------------------------

if ($Register) {
    Register-Backup
    exit 0
}

try {
    if (-not (Test-Path $DbBackupDir)) {
        throw "$DbBackupDir does not exist: install the backup with -Register first (as administrator)."
    }
    Invoke-Backup
    exit 0
} catch {
    Write-Log $_.Exception.Message 'ERROR'
    exit 1
}
