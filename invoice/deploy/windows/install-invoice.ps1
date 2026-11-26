<#
.SYNOPSIS
    Installs or updates Invoice Manager on a Windows PC: its own Java 21, Apache Tomcat 11 as a Windows service that
    starts with the computer, and the application WAR. Nothing needs to be installed before.

.DESCRIPTION
    First run (the service does not exist yet):
      1. downloads the Eclipse Temurin JRE 21 for Windows x64 (the SHA-256 checksum is checked) into
         <Program Files>\InvoiceManager\jre, or uses -JreArchive. This Java is used by Tomcat only: nothing is
         installed on the system (no PATH, no JAVA_HOME). -JavaHome uses a Java already installed instead;
      2. downloads Tomcat 11 for Windows (the SHA-512 checksum is checked), or uses -TomcatArchive;
      3. removes the sample applications (docs, examples, manager, host-manager, ROOT), makes Tomcat listen on
         127.0.0.1 only (unless -AllowNetworkAccess) and hides the Tomcat version on error pages;
      4. creates the data folder (uploads + configuration file with the database password), readable only by
         administrators, SYSTEM and the service;
      5. installs the Windows service: automatic start, LOCAL SERVICE account (not an administrator), starts after
         SQL Server, restarts by itself after a crash;
      6. puts an "Invoice Manager" shortcut on the desktop of every user.
    Every run (first run or update): stops the service, replaces the WAR, starts the service and waits until the
    login page answers. Tomcat, Java, their settings and the configuration file are kept on an update.
    With -UpdateJava, an update also replaces the embedded Java by the latest Temurin JRE 21 (security fixes).
    With -UpdateTomcat, an update also replaces Tomcat's bin and lib folders (conf is kept).
    Update safety: a backup is taken first (if the daily backup is installed; the update stops if it fails), the WAR
    being replaced is kept in <Program Files>\InvoiceManager\previous, and if the new WAR does not start the previous
    one is put back. When the application has started, the first-administrator password written by
    setup-database.ps1 is removed from the configuration file.

    Requirements: Windows PowerShell 5.1 or later, run as administrator; Internet access (or -JreArchive and
    -TomcatArchive); SQL Server with the db_invoice database and the invoice_app login
    (invoice/database/staging/init.sql, table.sql, data.sql - see DEPLOYMENT_GUIDE.md, section 3.3).

.EXAMPLE
    # First installation (asks for the SQL Server password of invoice_app):
    powershell -ExecutionPolicy Bypass -File .\install-invoice.ps1 -WarPath .\invoice-0.0.1-SNAPSHOT.war

.EXAMPLE
    # Update with a new WAR (same command):
    powershell -ExecutionPolicy Bypass -File .\install-invoice.ps1 -WarPath .\invoice-0.0.2.war

.EXAMPLE
    # Update of the application and of its Java (latest Temurin JRE 21):
    powershell -ExecutionPolicy Bypass -File .\install-invoice.ps1 -WarPath .\invoice-0.0.2.war -UpdateJava

.EXAMPLE
    # Without Internet access: give the archives, downloaded on another computer
    # (https://adoptium.net/temurin/releases/?os=windows&arch=x64&package=jre&version=21 : the .zip, not the .msi;
    #  https://tomcat.apache.org/download-11.cgi : "64-bit Windows zip"):
    .\install-invoice.ps1 -WarPath .\invoice.war `
        -JreArchive .\OpenJDK21U-jre_x64_windows_hotspot_21.0.5_11.zip `
        -TomcatArchive .\apache-tomcat-11.0.29-windows-x64.zip

.NOTES
    Uninstall:
        Stop-Service InvoiceTomcat
        & "C:\Program Files\InvoiceManager\tomcat\bin\tomcat11.exe" //DS//InvoiceTomcat
        Remove-Item "C:\Program Files\InvoiceManager" -Recurse -Force     # Tomcat and the embedded Java
        # C:\ProgramData\InvoiceManager holds the attachments and the configuration: delete it only on purpose.
    Logs: <Tomcat folder>\logs. The application (Spring) writes to <service name>-stdout.<date>.log.
#>
#Requires -RunAsAdministrator
[CmdletBinding()]
param(
    # The WAR built by "mvnw package" (invoice/target/invoice-<version>.war).
    [Parameter(Mandatory = $true)]
    [string] $WarPath,

    # Tomcat 11 version to download (Spring Boot 4 needs Tomcat 11).
    [string] $TomcatVersion = '11.0.29',

    # Local apache-tomcat-11.x-windows-x64.zip, instead of downloading it.
    [string] $TomcatArchive,

    # Local Temurin JRE 21 zip for Windows x64, instead of downloading it.
    [string] $JreArchive,

    # A Java 21+ already installed for all users, used instead of the embedded one.
    [string] $JavaHome,

    # Update only: also replace the embedded Java by the latest Temurin JRE 21.
    [switch] $UpdateJava,

    # Update only: also replace Tomcat's program files (bin and lib) by those of -TomcatVersion / -TomcatArchive
    # (security fixes). Its conf folder (ports, settings) and the application are kept.
    [switch] $UpdateTomcat,

    [string] $JreDir = (Join-Path $env:ProgramFiles 'InvoiceManager\jre'),
    [string] $InstallDir = (Join-Path $env:ProgramFiles 'InvoiceManager\tomcat'),
    [string] $DataDir = (Join-Path $env:ProgramData 'InvoiceManager'),
    [string] $ServiceName = 'InvoiceTomcat',
    [int] $Port = 8080,

    # URL path of the application: "invoice" gives http://localhost:8080/invoice/ ; "ROOT" gives http://localhost:8080/
    [string] $ContextPath = 'invoice',

    # Windows service of SQL Server (Tomcat starts after it). Found by itself when not given; "none" for a remote DB.
    [string] $SqlServiceName,

    [string] $DbUrl = 'jdbc:sqlserver://localhost:1433;databaseName=db_invoice;encrypt=true;trustServerCertificate=true',
    [string] $DbUser = 'invoice_app',
    [int] $HeapMaxMb = 1024,

    # Lets the other computers of the network open the application (plain HTTP: only on a trusted network).
    [switch] $AllowNetworkAccess
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

# Well-known accounts, by SID (the names change with the language of Windows).
$SidAdministrators = '*S-1-5-32-544'
$SidSystem = '*S-1-5-18'
$SidLocalService = '*S-1-5-19'
$ServiceAccount = 'NT Authority\LocalService'

function Write-Step([string] $Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Invoke-Native([string] $Description, [scriptblock] $Command) {
    & $Command
    if ($LASTEXITCODE -ne 0) {
        throw "$Description failed (exit code $LASTEXITCODE)."
    }
}

function Test-InUserProfile([string] $Path) {
    $usersRoot = Join-Path $env:SystemDrive 'Users'
    return $Path.StartsWith($usersRoot, [StringComparison]::OrdinalIgnoreCase)
}

function Get-JavaMajor([string] $Path) {
    $release = Join-Path $Path 'release'
    if (-not (Test-Path $release) -or -not (Test-Path (Join-Path $Path 'bin\server\jvm.dll'))) {
        return 0
    }
    $match = Select-String -Path $release -Pattern '^JAVA_VERSION="(\d+)' | Select-Object -First 1
    if ($null -eq $match) {
        return 0
    }
    return [int] $match.Matches[0].Groups[1].Value
}

function Install-Jre {
    # Downloads (or takes -JreArchive) the Temurin JRE 21 and puts it in $JreDir, replacing what is there.
    # The service must be stopped: its JVM is loaded from $JreDir\bin\server\jvm.dll.
    $work = Join-Path $env:TEMP ('invoice-jre-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $work | Out-Null
    try {
        if ($JreArchive) {
            $zip = (Resolve-Path $JreArchive).Path
        } else {
            Write-Step 'Finding the latest Eclipse Temurin JRE 21 for Windows x64'
            $api = 'https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jre&os=windows&vendor=eclipse'
            $assets = Invoke-RestMethod -UseBasicParsing -Uri $api
            $package = $null
            $release = $null
            foreach ($asset in @($assets)) {
                if ($asset.binary.package.name -like '*.zip') {
                    $package = $asset.binary.package
                    $release = $asset.release_name
                    break
                }
            }
            if ($null -eq $package) {
                throw "No Temurin JRE 21 zip for Windows x64 in the answer of $api."
            }
            Write-Step "Downloading Java $release ($($package.name))"
            $zip = Join-Path $work $package.name
            Invoke-WebRequest -UseBasicParsing -Uri $package.link -OutFile $zip
            $actual = (Get-FileHash -Algorithm SHA256 -Path $zip).Hash.ToLowerInvariant()
            if ($actual -ne ([string] $package.checksum).ToLowerInvariant()) {
                throw 'The Java download is damaged or was changed: its SHA-256 checksum does not match. Nothing was changed.'
            }
        }
        $extract = Join-Path $work 'extract'
        Expand-Archive -Path $zip -DestinationPath $extract
        $inner = Get-ChildItem $extract -Directory | Select-Object -First 1
        if ($null -eq $inner -or (Get-JavaMajor $inner.FullName) -lt 21) {
            throw 'The Java archive is not a Java 21+ for Windows x64 (release file or bin\server\jvm.dll missing).'
        }
        if (Test-Path $JreDir) {
            Remove-Item $JreDir -Recurse -Force
        }
        New-Item -ItemType Directory -Force -Path $JreDir | Out-Null
        Copy-Item -Path (Join-Path $inner.FullName '*') -Destination $JreDir -Recurse
    } finally {
        Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
    }
    Write-Step "Java $(Get-JavaMajor $JreDir) installed to $JreDir"
}

function Resolve-Java {
    if ($JavaHome) {
        $path = (Resolve-Path $JavaHome).Path
        if (Test-InUserProfile $path) {
            throw "Java is in a user profile ($path): the service account cannot read it. Leave out -JavaHome to use the embedded Java."
        }
        if ((Get-JavaMajor $path) -lt 21) {
            throw "$path is not Java 21 or later (or has no bin\server\jvm.dll)."
        }
        Write-Step "Java: $path (already installed)"
        return $path
    }
    if ((Test-Path $JreDir) -and (Get-JavaMajor $JreDir) -ge 21) {
        Write-Step "Java kept: $JreDir"
    } else {
        Install-Jre
    }
    return $JreDir
}

function Stop-InvoiceService {
    $service = Get-Service -Name $ServiceName
    if ($service.Status -ne 'Stopped') {
        Write-Step 'Stopping the service'
        Stop-Service -Name $ServiceName -Force
        $service.WaitForStatus('Stopped', (New-TimeSpan -Seconds 90))
    }
}

function Find-SqlService {
    if ($SqlServiceName -eq 'none') {
        return $null
    }
    if ($SqlServiceName) {
        return Get-Service -Name $SqlServiceName
    }
    return Get-Service -Name 'MSSQLSERVER', 'MSSQL$*' -ErrorAction SilentlyContinue | Select-Object -First 1
}

function Get-TomcatArchive([string] $WorkDir) {
    if ($TomcatArchive) {
        return (Resolve-Path $TomcatArchive).Path
    }
    $major = $TomcatVersion.Split('.')[0]
    $name = "apache-tomcat-$TomcatVersion-windows-x64.zip"
    $base = "https://archive.apache.org/dist/tomcat/tomcat-$major/v$TomcatVersion/bin"
    $zip = Join-Path $WorkDir $name
    $sha = "$zip.sha512"
    Write-Step "Downloading Tomcat $TomcatVersion"
    Invoke-WebRequest -UseBasicParsing -Uri "$base/$name" -OutFile $zip
    Invoke-WebRequest -UseBasicParsing -Uri "$base/$name.sha512" -OutFile $sha
    $expected = ((Get-Content $sha -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
    $actual = (Get-FileHash -Algorithm SHA512 -Path $zip).Hash.ToLowerInvariant()
    if ($expected -ne $actual) {
        throw "The Tomcat download is damaged or was changed: its SHA-512 checksum does not match. Nothing was installed."
    }
    return $zip
}

function Set-ServerXml([string] $TomcatDir) {
    $serverXml = Join-Path $TomcatDir 'conf\server.xml'
    $xml = New-Object System.Xml.XmlDocument
    $xml.PreserveWhitespace = $true
    $xml.Load($serverXml)

    $connector = $null
    foreach ($node in $xml.SelectNodes('/Server/Service/Connector')) {
        if ($node.GetAttribute('protocol') -eq 'HTTP/1.1') {
            $connector = $node
            break
        }
    }
    if ($null -eq $connector) {
        throw "No HTTP/1.1 connector in $serverXml."
    }
    $connector.SetAttribute('port', [string] $Port)
    if ($AllowNetworkAccess) {
        $connector.RemoveAttribute('address')
    } else {
        $connector.SetAttribute('address', '127.0.0.1')
    }

    # Error pages without the Tomcat version nor a stack trace.
    $hostNode = $xml.SelectSingleNode('/Server/Service/Engine/Host')
    if ($null -eq $hostNode.SelectSingleNode("Valve[@className='org.apache.catalina.valves.ErrorReportValve']")) {
        $valve = $xml.CreateElement('Valve')
        $valve.SetAttribute('className', 'org.apache.catalina.valves.ErrorReportValve')
        $valve.SetAttribute('showReport', 'false')
        $valve.SetAttribute('showServerInfo', 'false')
        [void] $hostNode.AppendChild($valve)
    }
    $xml.Save($serverXml)
}

function Get-TomcatPort([string] $TomcatDir) {
    $xml = New-Object System.Xml.XmlDocument
    $xml.Load((Join-Path $TomcatDir 'conf\server.xml'))
    foreach ($node in $xml.SelectNodes('/Server/Service/Connector')) {
        if ($node.GetAttribute('protocol') -eq 'HTTP/1.1') {
            return [int] $node.GetAttribute('port')
        }
    }
    return $Port
}

function ConvertTo-PropertyValue([string] $Value) {
    # .properties escaping: backslash doubled, characters outside printable ASCII as \uXXXX.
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
    $text = $builder.ToString()
    if ($text.StartsWith(' ')) {
        $text = '\' + $text
    }
    return $text
}

function Initialize-DataDir {
    $uploads = Join-Path $DataDir 'uploads'
    $config = Join-Path $DataDir 'config'
    New-Item -ItemType Directory -Force -Path $uploads, $config | Out-Null

    # Data folder: administrators and SYSTEM (full), the service (modify). Nobody else.
    Invoke-Native 'Setting the rights of the data folder' {
        & icacls.exe $DataDir /inheritance:r /grant:r "${SidAdministrators}:(OI)(CI)F" "${SidSystem}:(OI)(CI)F" "${SidLocalService}:(OI)(CI)M" /Q
    }
    # Configuration (database password): the service only reads it.
    Invoke-Native 'Setting the rights of the configuration folder' {
        & icacls.exe $config /inheritance:r /grant:r "${SidAdministrators}:(OI)(CI)F" "${SidSystem}:(OI)(CI)F" "${SidLocalService}:(OI)(CI)RX" /Q
    }

    $configFile = Join-Path $config 'application.properties'
    if (Test-Path $configFile) {
        Write-Step "Configuration kept: $configFile"
        return
    }

    $secure = Read-Host -AsSecureString "Password of the SQL Server login '$DbUser'"
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
    if ([string]::IsNullOrEmpty($password)) {
        throw 'The database password is required.'
    }

    $lines = @(
        '# Invoice Manager - configuration of this PC. Overrides the values packed in the WAR.',
        '# Read by Tomcat at startup (-Dspring.config.additional-location). Readable by administrators and the service only.',
        "spring.datasource.url=$(ConvertTo-PropertyValue $DbUrl)",
        "spring.datasource.username=$(ConvertTo-PropertyValue $DbUser)",
        "spring.datasource.password=$(ConvertTo-PropertyValue $password)",
        '# At boot, SQL Server may still be starting: wait for it up to 2 minutes instead of failing at once.',
        'spring.datasource.hikari.initialization-fail-timeout=120000',
        '# Production settings (errors without details, 2 h session): application-prod.properties in the WAR.',
        'spring.profiles.active=prod',
        "invoice.upload-dir=$($uploads -replace '\\', '/')"
    )
    # UTF-8 without BOM: a BOM would break the first key of the file.
    [IO.File]::WriteAllText($configFile, ($lines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding $false))
    $password = $null
    Write-Step "Configuration written: $configFile"
}

function Assert-CanInstall {
    if ((Test-Path $InstallDir) -and (Get-ChildItem $InstallDir -Force | Select-Object -First 1)) {
        throw "$InstallDir already exists and is not empty. Remove it or choose another -InstallDir."
    }
    if (Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue) {
        throw "Port $Port is already used on this PC. Stop the program that uses it, or choose another -Port."
    }
    if ($TomcatVersion.Split('.')[0] -ne '11' -and -not $TomcatArchive) {
        throw "Tomcat $TomcatVersion is not Tomcat 11: Spring Boot 4 needs Tomcat 11."
    }
}

function Install-Tomcat([string] $Java) {
    $work = Join-Path $env:TEMP ('invoice-install-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $work | Out-Null
    try {
        $zip = Get-TomcatArchive $work
        Write-Step "Installing Tomcat to $InstallDir"
        $extract = Join-Path $work 'extract'
        Expand-Archive -Path $zip -DestinationPath $extract
        $inner = Get-ChildItem $extract -Directory | Select-Object -First 1
        if ($null -eq $inner -or -not (Test-Path (Join-Path $inner.FullName 'bin\service.bat'))) {
            throw 'The archive is not Tomcat for Windows: bin\service.bat is missing. Use apache-tomcat-11.x-windows-x64.zip.'
        }
        New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
        Copy-Item -Path (Join-Path $inner.FullName '*') -Destination $InstallDir -Recurse
    } finally {
        Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
    }

    $procrun = Get-ChildItem (Join-Path $InstallDir 'bin') -Filter 'tomcat*.exe' |
        Where-Object { $_.Name -notmatch 'w\.exe$' } | Select-Object -First 1
    if ($null -eq $procrun) {
        throw 'tomcatNN.exe is missing from the Tomcat bin folder.'
    }

    Write-Step 'Removing the sample applications of Tomcat'
    foreach ($app in @('docs', 'examples', 'manager', 'host-manager', 'ROOT')) {
        Remove-Item (Join-Path $InstallDir "webapps\$app") -Recurse -Force -ErrorAction SilentlyContinue
    }

    Write-Step "Configuring Tomcat (port $Port, $(if ($AllowNetworkAccess) { 'all network interfaces' } else { 'this PC only' }))"
    Set-ServerXml $InstallDir

    # The service writes its logs, its temporary files and the unpacked WAR.
    New-Item -ItemType Directory -Force -Path (Join-Path $InstallDir 'conf\Catalina\localhost') | Out-Null
    foreach ($folder in @('logs', 'temp', 'work', 'webapps', 'conf\Catalina')) {
        $path = Join-Path $InstallDir $folder
        New-Item -ItemType Directory -Force -Path $path | Out-Null
        Invoke-Native "Setting the rights of $path" { & icacls.exe $path /grant "${SidLocalService}:(OI)(CI)M" /Q }
    }

    Write-Step "Installing the Windows service $ServiceName"
    $env:JAVA_HOME = $Java
    $env:JRE_HOME = $Java
    $env:CATALINA_HOME = $InstallDir
    $env:CATALINA_BASE = $InstallDir
    Invoke-Native 'service.bat install' { & (Join-Path $InstallDir 'bin\service.bat') install $ServiceName }

    $configLocation = 'file:' + ((Join-Path $DataDir 'config') -replace '\\', '/') + '/'
    Invoke-Native 'Configuring the service' {
        & $procrun.FullName "//US//$ServiceName" `
            --Startup=auto `
            "--DisplayName=Invoice Manager (Tomcat $TomcatVersion)" `
            '--Description=Invoice Manager web application (http://localhost). Starts with the computer.' `
            "--ServiceUser=$ServiceAccount" `
            --JvmMs=256 `
            "--JvmMx=$HeapMaxMb" `
            "++JvmOptions=-Dspring.config.additional-location=$configLocation"
    }

    $sql = Find-SqlService
    if ($null -ne $sql) {
        Write-Step "The service starts after SQL Server ($($sql.Name))"
        if ($sql.StartType -ne 'Automatic') {
            Set-Service -Name $sql.Name -StartupType Automatic
            Write-Step "SQL Server ($($sql.Name)) now starts with the computer"
        }
        Invoke-Native 'Adding the SQL Server dependency' { & sc.exe config $ServiceName depend= $sql.Name }
    } else {
        Write-Warning 'No local SQL Server service found: Tomcat does not wait for the database (use -SqlServiceName if SQL Server is on this PC).'
    }
    # After a crash: restart after 1 minute (3 times, counter reset after one day).
    Invoke-Native 'Setting the restart after a crash' {
        & sc.exe failure $ServiceName reset= 86400 actions= restart/60000/restart/60000/restart/60000
    }

    if ($AllowNetworkAccess) {
        Write-Warning 'The application is open to the network in plain HTTP: use it on a trusted network only.'
        New-NetFirewallRule -DisplayName "Invoice Manager (TCP $Port)" -Direction Inbound -Protocol TCP `
            -LocalPort $Port -Action Allow -Profile Domain, Private | Out-Null
    }
}

function Get-ServiceTomcatDir {
    $service = Get-CimInstance Win32_Service -Filter "Name='$ServiceName'"
    if ($service.PathName -match '^"?(.+?)\\bin\\tomcat\d*\.exe') {
        return $Matches[1]
    }
    throw "Cannot find the Tomcat folder of the service $ServiceName ($($service.PathName))."
}

function Get-ConfigFile {
    return (Join-Path $DataDir 'config\application.properties')
}

function Write-ConfigLines([string[]] $Lines) {
    # UTF-8 without BOM: a BOM would break the first key of the file.
    [IO.File]::WriteAllText((Get-ConfigFile), ($Lines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding $false))
}

function Confirm-ProdProfile {
    # Installations made before the "prod" profile existed: turn it on (errors without details, 2 h session).
    $file = Get-ConfigFile
    if (-not (Test-Path $file)) {
        return
    }
    $lines = @(Get-Content $file)
    if (@($lines | Where-Object { $_ -match '^\s*spring\.profiles\.active\s*=' }).Count -eq 0) {
        Write-Step 'Turning on the production profile in the configuration file'
        Write-ConfigLines ($lines + @('# Production settings: application-prod.properties in the WAR.', 'spring.profiles.active=prod'))
    }
}

function Remove-BootstrapAdmin {
    # The first administrator is created by the application at its first start; its password must not stay in a file.
    $file = Get-ConfigFile
    if (-not (Test-Path $file)) {
        return
    }
    $lines = @(Get-Content $file)
    $kept = @($lines | Where-Object { $_ -notmatch '^\s*invoice\.bootstrap-admin\.' })
    if ($kept.Count -ne $lines.Count) {
        Write-ConfigLines $kept
        Write-Step 'First-administrator password removed from the configuration file'
    }
}

function Invoke-PreUpdateBackup {
    # An update replaces the application (and may change what the database needs): back up first.
    $script = Join-Path $env:ProgramFiles 'InvoiceManager\backup\backup-invoice.ps1'
    if (-not (Test-Path $script)) {
        Write-Warning 'No backup script installed: the update goes on without a backup.'
        return
    }
    Write-Step 'Backup before the update'
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $script -DataDir $DataDir
    if ($LASTEXITCODE -ne 0) {
        throw 'The backup before the update failed: nothing was changed. See backups\backup.log, fix it, then run again.'
    }
}

function Update-TomcatFiles([string] $TomcatDir) {
    # New bin and lib over the old ones. conf (port, address, settings), webapps and logs are kept.
    Stop-InvoiceService
    $work = Join-Path $env:TEMP ('invoice-tomcat-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $work | Out-Null
    try {
        $zip = Get-TomcatArchive $work
        $extract = Join-Path $work 'extract'
        Expand-Archive -Path $zip -DestinationPath $extract
        $inner = Get-ChildItem $extract -Directory | Select-Object -First 1
        if ($null -eq $inner -or -not (Test-Path (Join-Path $inner.FullName 'bin\service.bat'))) {
            throw 'The archive is not Tomcat for Windows: bin\service.bat is missing. Nothing was changed.'
        }
        Write-Step "Replacing the program files of Tomcat in $TomcatDir"
        foreach ($folder in @('bin', 'lib')) {
            Copy-Item -Path (Join-Path $inner.FullName "$folder\*") -Destination (Join-Path $TomcatDir $folder) -Recurse -Force
        }
    } finally {
        Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
    }
}

function Show-Logs([string] $TomcatDir) {
    Write-Host ''
    Write-Host 'The application did not start. Last lines of the logs:' -ForegroundColor Red
    Get-ChildItem (Join-Path $TomcatDir 'logs') -Filter '*.log' | Sort-Object LastWriteTime -Descending |
        Select-Object -First 2 | ForEach-Object {
            Write-Host "--- $($_.FullName)" -ForegroundColor Yellow
            Get-Content $_.FullName -Tail 30
        }
}

function Deploy-War([string] $TomcatDir, [string] $War, [string] $Context, [string] $Url) {
    # Stops the service, replaces the application, starts it and waits for the login page. Returns $true when it answers.
    Stop-InvoiceService

    Write-Step "Deploying $([IO.Path]::GetFileName($War)) as /$Context"
    $webapps = Join-Path $TomcatDir 'webapps'
    Remove-Item (Join-Path $webapps $Context) -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $webapps "$Context.war") -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $TomcatDir "work\Catalina\localhost\$Context") -Recurse -Force -ErrorAction SilentlyContinue
    Copy-Item -Path $War -Destination (Join-Path $webapps "$Context.war")

    Write-Step 'Starting the service'
    Start-Service -Name $ServiceName

    $deadline = (Get-Date).AddMinutes(4)
    Write-Step "Waiting for ${Url}login (up to 4 minutes)"
    while ((Get-Date) -lt $deadline) {
        try {
            $response = Invoke-WebRequest -UseBasicParsing -Uri "${Url}login" -TimeoutSec 10
            if ($response.StatusCode -eq 200) {
                return $true
            }
        } catch {
            # Not ready yet.
        }
        if ((Get-Service -Name $ServiceName).Status -eq 'Stopped') {
            break
        }
        Start-Sleep -Seconds 5
    }
    return $false
}

function Publish-War([string] $TomcatDir, [string] $War) {
    $context = $ContextPath.Trim('/')
    if ($context -eq '' -or $context -eq 'ROOT') {
        $context = 'ROOT'
        $urlPath = ''
    } else {
        $urlPath = "/$context"
    }
    $url = "http://localhost:$(Get-TomcatPort $TomcatDir)$urlPath/"

    # Keep the version being replaced: it is put back if the new one does not start.
    $previousDir = Join-Path (Split-Path $TomcatDir -Parent) 'previous'
    $previousWar = Join-Path $previousDir "$context.war"
    $currentWar = Join-Path (Join-Path $TomcatDir 'webapps') "$context.war"
    $hadPrevious = $false
    if (Test-Path $currentWar) {
        New-Item -ItemType Directory -Force -Path $previousDir | Out-Null
        Copy-Item -Path $currentWar -Destination $previousWar -Force
        $hadPrevious = $true
    }

    $ready = Deploy-War $TomcatDir $War $context $url

    $shortcut = Join-Path $env:PUBLIC 'Desktop\Invoice Manager.url'
    [IO.File]::WriteAllText($shortcut, "[InternetShortcut]`r`nURL=$url`r`n", [Text.Encoding]::ASCII)

    if (-not $ready) {
        Show-Logs $TomcatDir
        if ($hadPrevious) {
            Write-Host ''
            Write-Host 'Putting back the previous version of the application...' -ForegroundColor Yellow
            if (Deploy-War $TomcatDir $previousWar $context $url) {
                Write-Host 'The previous version is running again. The new version was NOT installed.' -ForegroundColor Yellow
                Write-Host 'If the database was changed for the new version (migration), restore the backup taken before the update (restore-invoice.ps1).' -ForegroundColor Yellow
            } else {
                Write-Host 'The previous version does not start either. Restore the backup (restore-invoice.ps1) or call support.' -ForegroundColor Red
            }
        }
        exit 1
    }

    Remove-BootstrapAdmin

    Write-Host ''
    Write-Host "Invoice Manager is running: $url" -ForegroundColor Green
    Write-Host "It starts with the computer (service '$ServiceName'). Desktop shortcut: Invoice Manager."
    if (-not (Get-ScheduledTask -TaskName 'Invoice Manager - daily backup' -ErrorAction SilentlyContinue)) {
        Write-Host ''
        Write-Host 'No daily backup yet. Install it (as administrator), ideally with a copy outside this PC:' -ForegroundColor Yellow
        Write-Host "  .\backup-invoice.ps1 -Register -CopyTo '\\server\share\InvoiceManager'" -ForegroundColor Yellow
    }
}

# ---------------------------------------------------------------------------------------------------------------------

$war = (Resolve-Path $WarPath).Path
if ([IO.Path]::GetExtension($war) -ne '.war') {
    throw "$war is not a .war file."
}

if (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue) {
    Write-Step "Service $ServiceName found: update of the application$(if ($UpdateJava) { ' and of its Java' })"
    $tomcatDir = Get-ServiceTomcatDir
    Invoke-PreUpdateBackup
    if ($UpdateTomcat) {
        Update-TomcatFiles $tomcatDir
    }
    if ($UpdateJava) {
        if ($JavaHome) {
            throw '-UpdateJava updates the embedded Java only: update the Java given by -JavaHome with its own installer.'
        }
        if (-not (Test-Path $JreDir)) {
            throw "No embedded Java in ${JreDir}: this installation uses a Java installed on the system. Update that Java instead."
        }
        Stop-InvoiceService
        Install-Jre
    }
} else {
    if ($UpdateJava) {
        Write-Warning '-UpdateJava is for an update: this is a first installation, the latest Java 21 is installed anyway.'
    }
    if ($UpdateTomcat) {
        Write-Warning '-UpdateTomcat is for an update: this is a first installation, Tomcat is installed anyway.'
    }
    Assert-CanInstall
    $java = Resolve-Java
    Initialize-DataDir
    Install-Tomcat $java
    $tomcatDir = $InstallDir
}
if (-not (Test-Path (Join-Path $DataDir 'config\application.properties'))) {
    Initialize-DataDir
}
Confirm-ProdProfile

Publish-War $tomcatDir $war
