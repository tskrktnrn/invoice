<#
.SYNOPSIS
    Uninstalls Invoice Manager from a Windows PC. The data (database, attachments, configuration, backups) is KEPT
    unless -RemoveData is given.

.DESCRIPTION
    Always removed (what install-invoice.ps1 and backup-invoice.ps1 -Register created):
      - the Windows service InvoiceTomcat;
      - the scheduled task "Invoice Manager - daily backup";
      - the firewall rule "Invoice Manager (TCP <port>)" (only there after -AllowNetworkAccess);
      - the desktop shortcut;
      - the program folders <Program Files>\InvoiceManager\tomcat, jre, backup and previous.

    Kept by default: the database db_invoice, the login invoice_app, and <ProgramData>\InvoiceManager (uploads,
    config, backups). Running install.cmd again finds them and the application is back with its data.

    With -RemoveData, ALSO removed: the database, the login invoice_app, and the uploads, config and backups
    folders. A final backup (database + attachments) is first saved in -FinalBackupDir; if it fails, nothing is
    removed. The database is removed only when it is the local one named in the configuration file of this
    installation (or when -SqlInstance says where it is).

    Never removed: SQL Server itself (other programs may use it: uninstall it in Settings > Apps if it is not
    needed), its TCP and login settings, and the second copy of the backups (backup-invoice.ps1 -CopyTo).

    Only the folders listed above are deleted: any other file found in the two InvoiceManager folders is kept.
    Safe to run again after a failure.

.EXAMPLE
    # Remove the application, keep the data (as administrator):
    powershell -ExecutionPolicy Bypass -File .\uninstall-invoice.ps1

.EXAMPLE
    # Remove everything, with a final backup on an external disk:
    powershell -ExecutionPolicy Bypass -File .\uninstall-invoice.ps1 -RemoveData -FinalBackupDir E:\InvoiceFinal

.EXAMPLE
    # Reset a test VM: everything, no final backup, no question.
    powershell -ExecutionPolicy Bypass -File .\uninstall-invoice.ps1 -RemoveData -SkipFinalBackup -Yes
#>
#Requires -RunAsAdministrator
[CmdletBinding()]
param(
    # Also deletes the database, the login invoice_app, the attachments, the configuration and the backups.
    [switch] $RemoveData,

    # Where the final backup goes (with -RemoveData). Default: a new folder <system drive>\InvoiceManager-final-backup_<date>.
    [string] $FinalBackupDir,

    # With -RemoveData: no final backup. The data is lost for good.
    [switch] $SkipFinalBackup,

    # SQL Server instance holding the database, when it cannot be read from the configuration file (".\SQLEXPRESS").
    [string] $SqlInstance,

    [string] $InstallRoot = (Join-Path $env:ProgramFiles 'InvoiceManager'),
    [string] $DataDir = (Join-Path $env:ProgramData 'InvoiceManager'),
    [string] $ServiceName = 'InvoiceTomcat',

    # No question.
    [switch] $Yes
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$TaskName = 'Invoice Manager - daily backup'
$Login = 'invoice_app'

function Write-Step([string] $Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Remove-Folder([string] $Path) {
    if (Test-Path -LiteralPath $Path) {
        Write-Step "Deleting $Path"
        Remove-Item -LiteralPath $Path -Recurse -Force
    }
}

function Remove-EmptyFolder([string] $Path) {
    if (-not (Test-Path -LiteralPath $Path)) {
        return
    }
    $left = @(Get-ChildItem -LiteralPath $Path -Force)
    if ($left.Count -eq 0) {
        Remove-Item -LiteralPath $Path -Force
    } else {
        Write-Warning "$Path is kept: it still holds $(($left | ForEach-Object { $_.Name }) -join ', ')."
    }
}

function Read-Property([string] $File, [string] $Key) {
    # Value of a key of a .properties file written by the installation scripts ($null when absent).
    if (-not (Test-Path -LiteralPath $File)) {
        return $null
    }
    $prefix = "$Key="
    foreach ($line in @(Get-Content -LiteralPath $File)) {
        if ($line.StartsWith($prefix)) {
            return [regex]::Unescape($line.Substring($prefix.Length))
        }
    }
    return $null
}

function Find-Database([string] $ConfigFile) {
    # @{ Server; Name } of the LOCAL database of this installation, or $null when it cannot be told for sure.
    $url = Read-Property $ConfigFile 'spring.datasource.url'
    $name = 'db_invoice'
    $server = $null
    if ($url -and $url -match ';\s*databaseName=([^;]+)') {
        $name = $Matches[1].Trim()
    }
    if ($url -and $url -match '^jdbc:sqlserver://(localhost|127\.0\.0\.1|\.)(\\[A-Za-z0-9_$]+)?(:(\d+))?(;|$)') {
        if ($Matches.ContainsKey(4)) {
            $server = "tcp:localhost,$($Matches[4])"
        } elseif ($Matches.ContainsKey(2)) {
            $server = ".$($Matches[2])"
        } else {
            $server = '.'
        }
    }
    if ($SqlInstance) {
        $server = $SqlInstance
    }
    if (-not $server -or $name -notmatch '^[A-Za-z0-9_]+$') {
        return $null
    }
    return @{ Server = $server; Name = $name }
}

function Invoke-Sql([string] $Server, [string] $Sql, [hashtable] $Parameters = @{}) {
    $connection = New-Object System.Data.SqlClient.SqlConnection "Server=$Server;Database=master;Integrated Security=SSPI;Pooling=false;Application Name=Invoice uninstall"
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

function Test-Database([hashtable] $Db) {
    return (Invoke-Sql $Db.Server 'SELECT CASE WHEN DB_ID(@db) IS NULL THEN 0 ELSE 1 END' @{ '@db' = $Db.Name }) -eq 1
}

function Save-FinalBackup($Db, [string] $UploadDir, [string] $Destination, [bool] $Restrict) {
    New-Item -ItemType Directory -Force -Path $Destination | Out-Null
    if ($Restrict) {
        # Financial data: administrators and SYSTEM only.
        & icacls.exe $Destination /inheritance:r /grant:r '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' /Q | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Setting the rights of $Destination failed." }
    }

    if ($null -ne $Db -and (Test-Database $Db)) {
        # SQL Server writes the file with its own account: in a folder it can write to, then copied.
        $folder = Join-Path $DataDir 'backups\db'
        if (-not (Test-Path -LiteralPath $folder)) {
            $folder = [string] (Invoke-Sql $Db.Server "SELECT CAST(SERVERPROPERTY('InstanceDefaultBackupPath') AS NVARCHAR(4000))")
            if (-not $folder) {
                throw 'No folder where SQL Server can write the final backup (install the daily backup first, or use -SkipFinalBackup).'
            }
        }
        $name = "$($Db.Name)_final_$(Get-Date -Format 'yyyyMMdd_HHmmss').bak"
        $bak = Join-Path $folder $name
        Write-Step "Final backup of the database $($Db.Name)"
        [void] (Invoke-Sql $Db.Server 'BACKUP DATABASE @db TO DISK = @file WITH CHECKSUM, INIT' @{ '@db' = $Db.Name; '@file' = $bak })
        [void] (Invoke-Sql $Db.Server 'RESTORE VERIFYONLY FROM DISK = @file WITH CHECKSUM' @{ '@file' = $bak })
        $copy = Join-Path $Destination $name
        Copy-Item -LiteralPath $bak -Destination $copy
        if ((Get-FileHash -LiteralPath $bak).Hash -ne (Get-FileHash -LiteralPath $copy).Hash) {
            throw "The copy of the final backup is damaged: $copy"
        }
        Remove-Item -LiteralPath $bak -Force
    } else {
        Write-Warning 'No local database found: the final backup holds the attachments only.'
    }

    if (Test-Path -LiteralPath $UploadDir) {
        Write-Step 'Final copy of the attachments'
        & robocopy.exe $UploadDir (Join-Path $Destination 'uploads') /E /COPY:DAT /XJ /R:2 /W:5 /NP /NFL /NDL /NJH /NJS | Out-Null
        if ($LASTEXITCODE -ge 8) {
            throw "Copy of the attachments failed (robocopy code $LASTEXITCODE)."
        }
    }
    Write-Step "Final backup saved in $Destination"
}

# ---------------------------------------------------------------------------------------------------------------------

if (-not $RemoveData -and ($FinalBackupDir -or $SkipFinalBackup)) {
    throw '-FinalBackupDir and -SkipFinalBackup only make sense with -RemoveData.'
}
if ($FinalBackupDir -and $SkipFinalBackup) {
    throw 'Give -FinalBackupDir or -SkipFinalBackup, not both.'
}

# What is on this PC.
$service = Get-CimInstance Win32_Service -Filter "Name='$ServiceName'"
$tomcatDir = Join-Path $InstallRoot 'tomcat'
if ($null -ne $service -and $service.PathName -match '^"?(.+?)\\bin\\tomcat\d*\.exe') {
    $tomcatDir = $Matches[1]
}
$configFile = Join-Path $DataDir 'config\application.properties'
$uploadDir = Read-Property $configFile 'invoice.upload-dir'
if (-not $uploadDir) {
    $uploadDir = Join-Path $DataDir 'uploads'
}
$db = $null
if ($RemoveData) {
    $db = Find-Database $configFile
}

$restrictFinal = $false
if ($RemoveData -and -not $SkipFinalBackup) {
    if (-not $FinalBackupDir) {
        $FinalBackupDir = Join-Path "$env:SystemDrive\" "InvoiceManager-final-backup_$(Get-Date -Format 'yyyyMMdd_HHmmss')"
        $restrictFinal = $true
    }
    $full = [IO.Path]::GetFullPath($FinalBackupDir).TrimEnd('\') + '\'
    foreach ($folder in @($DataDir, $InstallRoot)) {
        if ($full.StartsWith([IO.Path]::GetFullPath($folder).TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase)) {
            throw "-FinalBackupDir must not be inside ${folder}: it would be deleted."
        }
    }
}

Write-Host ''
Write-Host 'Invoice Manager will be uninstalled from this PC:' -ForegroundColor Yellow
Write-Host "  - service $ServiceName, daily backup task, firewall rule, desktop shortcut"
Write-Host "  - programs in $InstallRoot"
if ($RemoveData) {
    if ($null -ne $db) {
        Write-Host "  - DATABASE $($db.Name) on $($db.Server) and login $Login" -ForegroundColor Red
    } else {
        Write-Host '  - the database is NOT removed: no local one found in the configuration (see -SqlInstance)'
    }
    Write-Host "  - ATTACHMENTS, CONFIGURATION and BACKUPS in $DataDir" -ForegroundColor Red
    if ($SkipFinalBackup) {
        Write-Host '  NO final backup: the data cannot be recovered from this PC.' -ForegroundColor Red
    } else {
        Write-Host "  A final backup is saved first in $FinalBackupDir"
    }
} else {
    Write-Host "  The data is KEPT (database, $DataDir)."
}
if (-not $Yes) {
    $word = if ($RemoveData) { 'DELETE' } else { 'YES' }
    if ((Read-Host "Type $word to continue") -cne $word) {
        Write-Host 'Cancelled: nothing was changed.'
        exit 1
    }
}

# 1. Stop the application, so that nothing is written after the final backup.
$wasRunning = $false
$running = Get-Service -Name $ServiceName -ErrorAction SilentlyContinue
if ($null -ne $running -and $running.Status -ne 'Stopped') {
    Write-Step 'Stopping the application'
    $wasRunning = $true
    Stop-Service -Name $ServiceName -Force
    $running.WaitForStatus('Stopped', (New-TimeSpan -Seconds 90))
}

# 2. Final backup: before anything is removed.
if ($RemoveData -and -not $SkipFinalBackup) {
    try {
        Save-FinalBackup $db $uploadDir $FinalBackupDir $restrictFinal
    } catch {
        if ($wasRunning) {
            Start-Service -Name $ServiceName
        }
        throw "The final backup failed, NOTHING was removed: $($_.Exception.Message)"
    }
}

# 3. Daily backup task.
$copyTo = $null
$task = Get-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
if ($null -ne $task) {
    $arguments = [string] (@($task.Actions)[0].Arguments)
    if ($arguments -match '-CopyTo "([^"]+)"') {
        $copyTo = $Matches[1]
    }
    Write-Step 'Removing the daily backup task'
    Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
    Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false
}

# 4. Service.
if ($null -ne $service) {
    Write-Step "Removing the service $ServiceName"
    $removed = $false
    if ($service.PathName -match '^"?(.+?\\bin\\tomcat\d*\.exe)' -and (Test-Path -LiteralPath $Matches[1])) {
        & $Matches[1] "//DS//$ServiceName"
        $removed = $LASTEXITCODE -eq 0
    }
    if (-not $removed) {
        & sc.exe delete $ServiceName | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "The service $ServiceName could not be removed (sc.exe code $LASTEXITCODE)."
        }
    }
}

# 5. Firewall rule and shortcut.
$rules = @(Get-NetFirewallRule -DisplayName 'Invoice Manager (TCP *)' -ErrorAction SilentlyContinue)
if ($rules.Count -gt 0) {
    Write-Step 'Removing the firewall rule'
    $rules | Remove-NetFirewallRule
}
$shortcut = Join-Path $env:PUBLIC 'Desktop\Invoice Manager.url'
if (Test-Path -LiteralPath $shortcut) {
    Remove-Item -LiteralPath $shortcut -Force
}

# 6. Programs. The Tomcat tray monitor and the like would keep files open.
$prefix = $InstallRoot.TrimEnd('\') + '\'
Get-Process | Where-Object { $_.Path -and $_.Path.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase) } |
    ForEach-Object { Stop-Process -Id $_.Id -Force -ErrorAction SilentlyContinue }
# A Tomcat installed elsewhere (-InstallDir) is deleted only when it really is a Tomcat.
if (Test-Path -LiteralPath (Join-Path $tomcatDir 'lib\catalina.jar')) {
    $previous = Join-Path (Split-Path $tomcatDir -Parent) 'previous'
    Remove-Folder $tomcatDir
    if (Test-Path -LiteralPath $previous) {
        Get-ChildItem -LiteralPath $previous -Filter '*.war' -File | Remove-Item -Force
        Remove-EmptyFolder $previous
    }
}
foreach ($name in @('tomcat', 'jre', 'backup', 'previous')) {
    Remove-Folder (Join-Path $InstallRoot $name)
}
Remove-EmptyFolder $InstallRoot

# 7. Data, only on demand. The configuration goes last: after a failure, running again still finds the database.
if ($RemoveData) {
    if ($null -ne $db) {
        if (Test-Database $db) {
            Write-Step "Deleting the database $($db.Name)"
            [void] (Invoke-Sql $db.Server "ALTER DATABASE [$($db.Name)] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE [$($db.Name)];")
        }
        Write-Step "Deleting the login $Login"
        [void] (Invoke-Sql $db.Server "IF SUSER_ID(N'$Login') IS NOT NULL DROP LOGIN [$Login];")
    }
    foreach ($name in @('uploads', 'backups', 'config')) {
        Remove-Folder (Join-Path $DataDir $name)
    }
    Remove-EmptyFolder $DataDir
}

Write-Host ''
Write-Host 'Invoice Manager is uninstalled.' -ForegroundColor Green
if (-not $RemoveData) {
    Write-Host "The data is kept (database and $DataDir): install.cmd brings the application back with it."
} elseif (-not $SkipFinalBackup) {
    Write-Host "Final backup: $FinalBackupDir (keep it in a safe place, or delete it on purpose)."
}
if ($copyTo) {
    Write-Host "The second copy of the backups is not touched: $copyTo"
}
Write-Host 'SQL Server is still installed (Settings > Apps to remove it, if nothing else uses it).'
