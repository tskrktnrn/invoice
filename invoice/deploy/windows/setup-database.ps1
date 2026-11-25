<#
.SYNOPSIS
    Prepares SQL Server for Invoice Manager on a Windows PC: installs SQL Server Express if needed, enables
    SQL logins and TCP port 1433, creates the db_invoice database, the invoice_app login, the tables and the
    reference data. Run it before install-invoice.ps1.

.DESCRIPTION
    1. SQL Server: when the instance (default SQLEXPRESS) does not exist, downloads the latest SQL Server Express from
       Microsoft (the Microsoft signature of every downloaded program is checked) and installs it silently: database
       engine only, automatic start, administrators of this PC as SQL administrators, update check off.
       The "sa" account gets a random password and is disabled (administration uses Windows logins).
    2. Mixed mode (SQL logins allowed): the application connects with the SQL login invoice_app.
    3. TCP/IP on port 1433, static (SQL Express uses a dynamic port by default): the application connects to
       localhost:1433. The port stays closed in the Windows firewall (local use only).
    4. Database and login:
         - creates db_invoice;
         - creates invoice_app with a random 32-character password (or -DbPassword), Windows password policy on.
           The password of init.sql is never used;
         - runs init.sql (database user and rights: read + write only), table.sql (tables), data.sql (reference
           data, and the test administrator of data.sql);
         - writes the password to <DataDir>\config\application.properties (readable by administrators, SYSTEM and
           the Tomcat service only). install-invoice.ps1 then keeps this file: no password to type.
    Safe to run again: what exists is kept. The password of invoice_app is changed only when the configuration
    file is missing (it is the only place where the password is written).

    The SQL files are looked for next to this script, then in ..\..\database\staging (repository layout).

.EXAMPLE
    # On a new PC (as administrator), then install the application:
    powershell -ExecutionPolicy Bypass -File .\setup-database.ps1
    powershell -ExecutionPolicy Bypass -File .\install-invoice.ps1 -WarPath .\invoice-0.0.1-SNAPSHOT.war

.EXAMPLE
    # Without Internet access: give the SQL Server Express installer downloaded on another computer
    # (SQLEXPR_x64_ENU.exe, from the SQL Server Express installer: "Download Media" > "Express Core"):
    .\setup-database.ps1 -SqlSetup .\SQLEXPR_x64_ENU.exe

.NOTES
    SQL Server Express limits: 10 GB per database, 1 CPU socket (up to 4 cores), about 1.4 GB of memory for data.
    Setup logs of SQL Server: C:\Program Files\Microsoft SQL Server\<version>\Setup Bootstrap\Log\Summary.txt
    The download link gives the latest SQL Server Express (2025 when this script was written); the script reads
    the instance folder from the registry, so it works with 2019, 2022 and 2025 alike.
#>
#Requires -RunAsAdministrator
[CmdletBinding()]
param(
    # SQL Server instance name. "MSSQLSERVER" means the default instance. When not given: the instance already
    # installed on this PC, or SQLEXPRESS (installed) when there is none.
    [ValidatePattern('^[A-Za-z][A-Za-z0-9_]{0,15}$')]
    [string] $InstanceName = 'SQLEXPRESS',

    # SQLEXPR_x64_ENU.exe (or an extracted setup.exe), instead of downloading SQL Server Express.
    [string] $SqlSetup,

    # Folder of init.sql, table.sql and data.sql. Found by itself when not given.
    [string] $SqlScriptsDir,

    # Password of invoice_app, instead of a random one.
    [SecureString] $DbPassword,

    [int] $TcpPort = 1433,
    [string] $DataDir = (Join-Path $env:ProgramData 'InvoiceManager')
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

# Fixed by the SQL scripts (init.sql, table.sql, data.sql) and by the application.
$Database = 'db_invoice'
$Login = 'invoice_app'
$SqlExpressDownload = 'https://go.microsoft.com/fwlink/p/?linkid=2216019'   # latest SQL Server Express installer (Microsoft)

# Without -InstanceName, an instance already installed on this PC (any edition: Express, Developer, Standard...) is
# used; SQL Server Express is installed only when there is none.
if (-not $PSBoundParameters.ContainsKey('InstanceName')) {
    $existing = @(Get-Service -Name 'MSSQLSERVER', 'MSSQL$*' -ErrorAction SilentlyContinue)
    if ($existing.Count -gt 1) {
        throw "Several SQL Server instances on this PC ($(($existing | ForEach-Object { $_.Name }) -join ', ')): choose one with -InstanceName (MSSQLSERVER for the default instance)."
    }
    if ($existing.Count -eq 1) {
        if ($existing[0].Name -eq 'MSSQLSERVER') {
            $InstanceName = 'MSSQLSERVER'
        } else {
            $InstanceName = $existing[0].Name.Substring('MSSQL$'.Length)
        }
    }
}
if ($InstanceName -eq 'MSSQLSERVER') {
    $ServiceName = 'MSSQLSERVER'
    $Server = '.'
} else {
    $ServiceName = 'MSSQL$' + $InstanceName
    $Server = '.\' + $InstanceName
}

function Write-Step([string] $Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Get-AccountName([string] $Sid) {
    return (New-Object Security.Principal.SecurityIdentifier $Sid).Translate([Security.Principal.NTAccount]).Value
}

function New-Password {
    # 32 characters: upper and lower case letters, digits and symbols (Windows password policy), without the
    # characters that need escaping (quotes, backslash, $, ;, spaces), and without "invoice" or "app" in it
    # (the policy refuses a password that contains a part of the login name).
    $sets = @('ABCDEFGHJKLMNPQRSTUVWXYZ', 'abcdefghijkmnopqrstuvwxyz', '23456789', '!#%+-=?@_~')
    $all = -join $sets
    $random = New-Object System.Security.Cryptography.RNGCryptoServiceProvider
    try {
        while ($true) {
            $bytes = New-Object byte[] 32
            $random.GetBytes($bytes)
            $chars = for ($i = 0; $i -lt 32; $i++) {
                if ($i -lt $sets.Count) { $set = $sets[$i] } else { $set = $all }
                $set[$bytes[$i] % $set.Length]
            }
            # Shuffle, so that the four guaranteed kinds are not always first.
            $password = -join ($chars | Sort-Object { Get-Random })
            if ($password -notmatch 'invoice|app') {
                return $password
            }
        }
    } finally {
        $random.Dispose()
    }
}

function ConvertFrom-SecureStringPlain([SecureString] $Secure) {
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

function Assert-MicrosoftSigned([string] $Path) {
    $signature = Get-AuthenticodeSignature -FilePath $Path
    if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch 'O=Microsoft Corporation') {
        throw "$Path is not signed by Microsoft ($($signature.Status)): it is not run."
    }
}

function Invoke-Program([string] $Path, [string] $Arguments, [int[]] $SuccessCodes = @(0)) {
    $process = Start-Process -FilePath $Path -ArgumentList $Arguments -Wait -PassThru -NoNewWindow
    if ($SuccessCodes -notcontains $process.ExitCode) {
        throw "$([IO.Path]::GetFileName($Path)) failed (exit code $($process.ExitCode))."
    }
    return $process.ExitCode
}

function Open-Sql([string] $Target, [string] $InDatabase = 'master') {
    $connection = New-Object System.Data.SqlClient.SqlConnection "Server=$Target;Database=$InDatabase;Integrated Security=SSPI;Application Name=Invoice setup"
    # PRINT messages of the scripts.
    $connection.add_InfoMessage({ param($source, $info) Write-Host "    $($info.Message)" -ForegroundColor DarkGray })
    $connection.Open()
    return $connection
}

function Invoke-Sql([System.Data.SqlClient.SqlConnection] $Connection, [string] $Sql, [hashtable] $Parameters = @{}) {
    $command = $Connection.CreateCommand()
    $command.CommandText = $Sql
    $command.CommandTimeout = 0
    foreach ($key in $Parameters.Keys) {
        [void] $command.Parameters.AddWithValue($key, $Parameters[$key])
    }
    return $command.ExecuteScalar()
}

function Invoke-SqlFile([System.Data.SqlClient.SqlConnection] $Connection, [string] $Path) {
    # Same as sqlcmd -i: the file is cut into batches at the "GO" lines, run one after the other on one connection
    # (so that "USE [db]" applies to the next batches).
    $text = [IO.File]::ReadAllText($Path)
    $batches = [regex]::Split($text, '^\s*GO\s*;?\s*(?:--[^\r\n]*)?\r?$', 'Multiline, IgnoreCase')
    $number = 0
    foreach ($batch in $batches) {
        $number++
        if ($batch.Trim() -eq '') {
            continue
        }
        try {
            [void] (Invoke-Sql $Connection $batch)
        } catch {
            $exception = $_.Exception
            if ($null -ne $exception.InnerException) {
                $exception = $exception.InnerException
            }
            throw "$([IO.Path]::GetFileName($Path)), batch $number : $($exception.Message)"
        }
    }
}

function Find-SqlScripts {
    $candidates = @()
    if ($SqlScriptsDir) { $candidates += $SqlScriptsDir }
    $candidates += $PSScriptRoot
    $candidates += Join-Path $PSScriptRoot '..\..\database\staging'
    foreach ($folder in $candidates) {
        if ((Test-Path (Join-Path $folder 'init.sql')) -and (Test-Path (Join-Path $folder 'table.sql')) -and
                (Test-Path (Join-Path $folder 'data.sql'))) {
            return (Resolve-Path $folder).Path
        }
    }
    throw 'init.sql, table.sql and data.sql not found: put them next to this script, or give their folder with -SqlScriptsDir.'
}

function Install-SqlExpress {
    $work = Join-Path $env:TEMP ('invoice-sql-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $work | Out-Null
    try {
        if ($SqlSetup) {
            $package = (Resolve-Path $SqlSetup).Path
        } else {
            Write-Step 'Downloading the SQL Server Express installer (Microsoft)'
            $bootstrapper = Join-Path $work 'SQL-SSEI-Expr.exe'
            Invoke-WebRequest -UseBasicParsing -Uri $SqlExpressDownload -OutFile $bootstrapper
            Assert-MicrosoftSigned $bootstrapper
            Write-Step 'Downloading SQL Server Express (about 250 MB, a few minutes)'
            $media = Join-Path $work 'media'
            [void] (Invoke-Program $bootstrapper "/ACTION=Download /MEDIAPATH=`"$media`" /MEDIATYPE=Core /QUIET")
            $found = Get-ChildItem $media -Recurse -Filter 'SQLEXPR*.exe' | Select-Object -First 1
            if ($null -eq $found) {
                throw "The SQL Server download gave no SQLEXPR*.exe in $media. Download it by hand and give it with -SqlSetup."
            }
            $package = $found.FullName
        }
        Assert-MicrosoftSigned $package

        if ([IO.Path]::GetFileName($package) -ieq 'setup.exe') {
            $setup = $package
        } else {
            Write-Step 'Extracting the SQL Server setup'
            $extract = Join-Path $work 'setup'
            [void] (Invoke-Program $package "/q /x:`"$extract`"")
            $setup = Join-Path $extract 'setup.exe'
            if (-not (Test-Path $setup)) {
                throw "No setup.exe after extracting $package."
            }
        }

        $admins = @((Get-AccountName 'S-1-5-32-544'), [Security.Principal.WindowsIdentity]::GetCurrent().Name) |
            Select-Object -Unique | ForEach-Object { "`"$_`"" }
        $saPassword = New-Password
        Write-Step "Installing SQL Server Express, instance $InstanceName (5 to 15 minutes)"
        $arguments = '/Q /ACTION=Install /IACCEPTSQLSERVERLICENSETERMS /FEATURES=SQLENGINE ' +
            "/INSTANCENAME=$InstanceName /SQLSVCSTARTUPTYPE=Automatic /BROWSERSVCSTARTUPTYPE=Disabled " +
            "/SECURITYMODE=SQL /SAPWD=`"$saPassword`" /SQLSYSADMINACCOUNTS=$($admins -join ' ') " +
            '/TCPENABLED=1 /UPDATEENABLED=False /HIDECONSOLE'
        try {
            $code = Invoke-Program $setup $arguments @(0, 3010)
        } catch {
            # Latest setup summary, whatever the SQL Server version folder (150, 160, 170...).
            $summary = Get-ChildItem (Join-Path $env:ProgramFiles 'Microsoft SQL Server') -Filter 'Summary.txt' -Recurse -ErrorAction SilentlyContinue |
                Sort-Object LastWriteTime -Descending | Select-Object -First 1 -ExpandProperty FullName
            if ($summary) {
                Write-Host "--- $summary" -ForegroundColor Yellow
                Get-Content $summary -Tail 40
            }
            throw
        }
        $saPassword = $null
        if ($code -eq 3010) {
            Write-Warning 'SQL Server asks for a restart of the PC. The setup goes on; restart the PC at the end.'
        }
    } finally {
        Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
    }
    return $true
}

function Restart-SqlService {
    $dependents = @(Get-Service -Name $ServiceName -DependentServices | Where-Object { $_.Status -eq 'Running' })
    Restart-Service -Name $ServiceName -Force
    (Get-Service -Name $ServiceName).WaitForStatus('Running', (New-TimeSpan -Minutes 2))
    foreach ($service in $dependents) {
        Start-Service -Name $service.Name
    }
}

function Set-SqlNetwork {
    $names = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Microsoft SQL Server\Instance Names\SQL'
    $property = $names.PSObject.Properties[$InstanceName]
    if ($null -eq $property) {
        throw "Instance $InstanceName not found in the registry."
    }
    $tcp = "HKLM:\SOFTWARE\Microsoft\Microsoft SQL Server\$($property.Value)\MSSQLServer\SuperSocketNetLib\Tcp"
    $enabled = (Get-ItemProperty $tcp).Enabled
    $ipAll = Get-ItemProperty "$tcp\IPAll"
    if ($enabled -eq 1 -and $ipAll.TcpPort -eq [string] $TcpPort -and [string]::IsNullOrEmpty($ipAll.TcpDynamicPorts)) {
        Write-Step "TCP/IP already on port $TcpPort"
        return $false
    }
    $sqlPid = (Get-CimInstance Win32_Service -Filter "Name='$ServiceName'").ProcessId
    $other = Get-NetTCPConnection -State Listen -LocalPort $TcpPort -ErrorAction SilentlyContinue |
        Where-Object { $_.OwningProcess -ne $sqlPid } | Select-Object -First 1
    if ($null -ne $other) {
        $name = (Get-Process -Id $other.OwningProcess -ErrorAction SilentlyContinue).ProcessName
        throw "Port $TcpPort is already used by another program ($name, process $($other.OwningProcess)). Choose another -TcpPort (and give the same port to install-invoice.ps1 with -DbUrl)."
    }
    Write-Step "Enabling TCP/IP on port $TcpPort (static)"
    Set-ItemProperty $tcp -Name Enabled -Value 1
    Set-ItemProperty "$tcp\IPAll" -Name TcpDynamicPorts -Value ''
    Set-ItemProperty "$tcp\IPAll" -Name TcpPort -Value ([string] $TcpPort)
    return $true
}

function ConvertTo-PropertyValue([string] $Value) {
    $builder = New-Object System.Text.StringBuilder
    foreach ($char in $Value.ToCharArray()) {
        $code = [int] $char
        if ($char -eq '\') {
            [void] $builder.Append('\\')
        } elseif ($code -lt 32 -or $code -gt 126) {
            [void] $builder.Append(('\u{0:x4}' -f $code))
        } else {
            [void] $builder.Append($char)
        }
    }
    return $builder.ToString()
}

function Write-AppConfig([string] $Password) {
    # Same folders, rights and keys as install-invoice.ps1 (which then keeps this file).
    $uploads = Join-Path $DataDir 'uploads'
    $config = Join-Path $DataDir 'config'
    New-Item -ItemType Directory -Force -Path $uploads, $config | Out-Null
    & icacls.exe $DataDir /inheritance:r /grant:r '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' '*S-1-5-19:(OI)(CI)M' /Q | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Setting the rights of $DataDir failed." }
    & icacls.exe $config /inheritance:r /grant:r '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' '*S-1-5-19:(OI)(CI)RX' /Q | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Setting the rights of $config failed." }

    $url = "jdbc:sqlserver://localhost:$TcpPort;databaseName=$Database;encrypt=true;trustServerCertificate=true"
    $lines = @(
        '# Invoice Manager - configuration of this PC. Overrides the values packed in the WAR.',
        '# Written by setup-database.ps1. Readable by administrators, SYSTEM and the Tomcat service only.',
        "spring.datasource.url=$url",
        "spring.datasource.username=$Login",
        "spring.datasource.password=$(ConvertTo-PropertyValue $Password)",
        '# At boot, SQL Server may still be starting: wait for it up to 2 minutes instead of failing at once.',
        'spring.datasource.hikari.initialization-fail-timeout=120000',
        "invoice.upload-dir=$($uploads -replace '\\', '/')"
    )
    $file = Join-Path $config 'application.properties'
    [IO.File]::WriteAllText($file, ($lines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding $false))
    Write-Step "Password of $Login written to $file"
}

# ---------------------------------------------------------------------------------------------------------------------

$scripts = Find-SqlScripts
Write-Step "SQL scripts: $scripts"

# 1. SQL Server
$installed = $false
if (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue) {
    $edition = $null
    try {
        $instanceId = (Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Microsoft SQL Server\Instance Names\SQL').PSObject.Properties[$InstanceName].Value
        $edition = (Get-ItemProperty "HKLM:\SOFTWARE\Microsoft\Microsoft SQL Server\$instanceId\Setup").Edition
    } catch {
        # Edition only shown for information.
    }
    Write-Step "SQL Server instance $InstanceName already installed$(if ($edition) { " ($edition)" }): not installed again"
    if ($edition -like 'Developer*') {
        Write-Warning 'SQL Server Developer is licensed for development and tests only, not for daily use by a user. On a real PC, use SQL Server Express (free) or a licensed edition.'
    }
} else {
    $installed = Install-SqlExpress
}
$service = Get-Service -Name $ServiceName
if ($service.StartType -ne 'Automatic') {
    Set-Service -Name $ServiceName -StartupType Automatic
}
if ($service.Status -ne 'Running') {
    Start-Service -Name $ServiceName
    $service.WaitForStatus('Running', (New-TimeSpan -Minutes 2))
}

# 2. Mixed mode, 3. TCP/IP
$restart = $false
$connection = Open-Sql $Server
try {
    if ((Invoke-Sql $connection "SELECT CAST(SERVERPROPERTY('IsIntegratedSecurityOnly') AS INT)") -eq 1) {
        Write-Step 'Allowing SQL logins (mixed mode)'
        [void] (Invoke-Sql $connection "EXEC xp_instance_regwrite N'HKEY_LOCAL_MACHINE', N'Software\Microsoft\MSSQLServer\MSSQLServer', N'LoginMode', REG_DWORD, 2")
        $restart = $true
    } else {
        Write-Step 'SQL logins already allowed (mixed mode)'
    }
    if ($installed) {
        # Administration with Windows logins only: the sa account (random password, never shown) is disabled.
        [void] (Invoke-Sql $connection 'ALTER LOGIN [sa] DISABLE')
    }
} finally {
    $connection.Dispose()
}
if (Set-SqlNetwork) {
    $restart = $true
}
if ($restart) {
    Write-Step 'Restarting SQL Server'
    Restart-SqlService
}

# From here on, through TCP: the same way as the application.
$tcpServer = "tcp:localhost,$TcpPort"
$connection = Open-Sql $tcpServer
try {
    Write-Step "SQL Server answers on localhost:$TcpPort"

    # 4. Database and login
    [void] (Invoke-Sql $connection @'
IF DB_ID(@db) IS NULL
BEGIN
    DECLARE @sql NVARCHAR(300) = N'CREATE DATABASE ' + QUOTENAME(@db);
    EXEC (@sql);
END;
'@ @{ '@db' = $Database })

    $configFile = Join-Path $DataDir 'config\application.properties'
    $loginExists = [bool] (Invoke-Sql $connection 'SELECT CASE WHEN SUSER_ID(@login) IS NULL THEN 0 ELSE 1 END' @{ '@login' = $Login })
    if ($loginExists -and (Test-Path $configFile) -and $null -eq $DbPassword) {
        Write-Step "Login $Login and its configuration file kept"
    } else {
        if ($null -ne $DbPassword) {
            $password = ConvertFrom-SecureStringPlain $DbPassword
            if ($password.Length -lt 12 -or $password.Length -gt 128) {
                throw 'The password of invoice_app must have 12 to 128 characters.'
            }
        } else {
            $password = New-Password
        }
        Write-Step "$(if ($loginExists) { 'Changing the password of' } else { 'Creating' }) the login $Login"
        # The password is a parameter; QUOTENAME(..., '''') quotes it on the server side.
        [void] (Invoke-Sql $connection @'
DECLARE @sql NVARCHAR(MAX);
IF SUSER_ID(@login) IS NULL
    SET @sql = N'CREATE LOGIN ' + QUOTENAME(@login) + N' WITH PASSWORD = ' + QUOTENAME(@password, '''')
             + N', DEFAULT_DATABASE = ' + QUOTENAME(@db) + N', CHECK_POLICY = ON, CHECK_EXPIRATION = OFF';
ELSE
    SET @sql = N'ALTER LOGIN ' + QUOTENAME(@login) + N' WITH PASSWORD = ' + QUOTENAME(@password, '''')
             + N', CHECK_POLICY = ON, CHECK_EXPIRATION = OFF';
EXEC (@sql);
'@ @{ '@login' = $Login; '@password' = $password; '@db' = $Database })
        Write-AppConfig $password
        $password = $null
    }

    # init.sql: the database and the login exist, so it only creates the database user and its rights.
    foreach ($file in @('init.sql', 'table.sql', 'data.sql')) {
        Write-Step "Running $file"
        Invoke-SqlFile $connection (Join-Path $scripts $file)
    }
} finally {
    $connection.Dispose()
}

# Check: the application's login works through TCP.
$check = Get-Content (Join-Path $DataDir 'config\application.properties') |
    Where-Object { $_ -like 'spring.datasource.password=*' } | Select-Object -First 1
# The value is in .properties escaping (\\ and \uXXXX), which Regex.Unescape reads back.
$builder = New-Object System.Data.SqlClient.SqlConnectionStringBuilder
$builder['Data Source'] = $tcpServer
$builder['Initial Catalog'] = $Database
$builder['User ID'] = $Login
$builder['Password'] = [regex]::Unescape($check.Substring('spring.datasource.password='.Length))
$builder['Application Name'] = 'Invoice setup check'
$appConnection = New-Object System.Data.SqlClient.SqlConnection $builder.ConnectionString
$builder = $null
try {
    $appConnection.Open()
    $tables = Invoke-Sql $appConnection "SELECT COUNT(*) FROM sys.tables WHERE schema_id = SCHEMA_ID('dbo')"
    Write-Step "Login $Login works: $tables tables visible in $Database"
} finally {
    $appConnection.Dispose()
}

Write-Host ''
Write-Host "SQL Server is ready: instance $InstanceName, database $Database, localhost:$TcpPort." -ForegroundColor Green
Write-Host 'Next step (same window):' -ForegroundColor Green
Write-Host '  powershell -ExecutionPolicy Bypass -File .\install-invoice.ps1 -WarPath .\invoice-0.0.1-SNAPSHOT.war'
Write-Host ''
Write-Host 'data.sql created the TEST administrator (email and password in data.sql, near line 130).' -ForegroundColor Yellow
Write-Host 'On a real PC: log in with it, create a named administrator, then deactivate the test one.' -ForegroundColor Yellow
