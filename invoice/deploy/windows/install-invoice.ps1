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

function Publish-War([string] $TomcatDir, [string] $War) {
    $context = $ContextPath.Trim('/')
    if ($context -eq '' -or $context -eq 'ROOT') {
        $context = 'ROOT'
        $urlPath = ''
    } else {
        $urlPath = "/$context"
    }

    Stop-InvoiceService

    Write-Step "Deploying $([IO.Path]::GetFileName($War)) as /$context"
    $webapps = Join-Path $TomcatDir 'webapps'
    Remove-Item (Join-Path $webapps $context) -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $webapps "$context.war") -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $TomcatDir "work\Catalina\localhost\$context") -Recurse -Force -ErrorAction SilentlyContinue
    Copy-Item -Path $War -Destination (Join-Path $webapps "$context.war")

    Write-Step 'Starting the service'
    Start-Service -Name $ServiceName

    $tomcatPort = Get-TomcatPort $TomcatDir
    $url = "http://localhost:$tomcatPort$urlPath/"
    $deadline = (Get-Date).AddMinutes(4)
    $ready = $false
    Write-Step "Waiting for ${url}login (up to 4 minutes)"
    while ((Get-Date) -lt $deadline) {
        try {
            $response = Invoke-WebRequest -UseBasicParsing -Uri "${url}login" -TimeoutSec 10
            if ($response.StatusCode -eq 200) {
                $ready = $true
                break
            }
        } catch {
            # Not ready yet.
        }
        if ((Get-Service -Name $ServiceName).Status -eq 'Stopped') {
            break
        }
        Start-Sleep -Seconds 5
    }

    $shortcut = Join-Path $env:PUBLIC 'Desktop\Invoice Manager.url'
    [IO.File]::WriteAllText($shortcut, "[InternetShortcut]`r`nURL=$url`r`n", [Text.Encoding]::ASCII)

    if (-not $ready) {
        Write-Host ''
        Write-Host 'The application did not start. Last lines of the logs:' -ForegroundColor Red
        Get-ChildItem (Join-Path $TomcatDir 'logs') -Filter '*.log' | Sort-Object LastWriteTime -Descending |
            Select-Object -First 2 | ForEach-Object {
                Write-Host "--- $($_.FullName)" -ForegroundColor Yellow
                Get-Content $_.FullName -Tail 30
            }
        exit 1
    }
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
    Assert-CanInstall
    $java = Resolve-Java
    Initialize-DataDir
    Install-Tomcat $java
    $tomcatDir = $InstallDir
}
if (-not (Test-Path (Join-Path $DataDir 'config\application.properties'))) {
    Initialize-DataDir
}

Publish-War $tomcatDir $war
