<#
.SYNOPSIS
    Builds the "setup" folder to copy to a Windows PC: install.cmd, the three installation scripts, the WAR and the
    SQL files. Run on the development PC; the folder is created in invoice\target\setup (ignored by Git).

.DESCRIPTION
    The copy of init.sql has its development password replaced by a placeholder: setup-database.ps1 creates the
    invoice_app login itself, with a random password, before running init.sql, so that line is never used.

.EXAMPLE
    # From the invoice folder (the Maven project):
    powershell -ExecutionPolicy Bypass -File .\deploy\windows\make-setup.ps1 -Build
#>
[CmdletBinding()]
param(
    # Builds the WAR first (mvnw package -DskipTests). Without it, the WAR already in target\ is used.
    [switch] $Build,

    [string] $Output
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$project = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $Output) {
    $Output = Join-Path $project 'target\setup'
}

if ($Build) {
    Write-Host '==> Building the WAR' -ForegroundColor Cyan
    Push-Location $project
    try {
        & (Join-Path $project 'mvnw.cmd') -B -ntp package -DskipTests
        if ($LASTEXITCODE -ne 0) { throw 'The Maven build failed.' }
    } finally {
        Pop-Location
    }
}

$war = Get-ChildItem (Join-Path $project 'target') -Filter '*.war' | Sort-Object LastWriteTime -Descending |
    Select-Object -First 1
if ($null -eq $war) {
    throw 'No WAR in target\: run this script with -Build.'
}

if (Test-Path $Output) {
    Remove-Item $Output -Recurse -Force
}
New-Item -ItemType Directory -Path $Output | Out-Null

foreach ($file in @('install.cmd', 'setup-database.ps1', 'install-invoice.ps1', 'backup-invoice.ps1', 'restore-invoice.ps1', 'uninstall-invoice.ps1', 'LISEZMOI.txt')) {
    Copy-Item (Join-Path $PSScriptRoot $file) $Output
}
Copy-Item $war.FullName $Output
foreach ($file in @('table.sql', 'data.sql')) {
    Copy-Item (Join-Path $project "database\staging\$file") $Output
}
# Numbered migrations: setup-database.ps1 applies those after 023 (earlier ones are in table.sql).
$migrations = Join-Path $Output 'migrations'
New-Item -ItemType Directory -Path $migrations | Out-Null
Copy-Item (Join-Path $project 'database\migrations\*.sql') $migrations
# data.sql must hold reference data only: no account may be installed with a known password.
if ((Get-Content (Join-Path $Output 'data.sql') -Raw) -match 'app_user') {
    throw 'data.sql inserts into app_user: a default account must never be installed. Move it to database\dev-only.'
}

# init.sql without the development password.
$init = [IO.File]::ReadAllText((Join-Path $project 'database\staging\init.sql'))
$pattern = "(CREATE LOGIN \[invoice_app\]\s+WITH PASSWORD\s*=\s*N')[^']*(')"
if ([regex]::Matches($init, $pattern).Count -ne 1) {
    throw 'init.sql: the CREATE LOGIN password line was not found once. Check init.sql before copying it.'
}
$init = [regex]::Replace($init, $pattern, '${1}NOT-USED-setup-database-creates-the-login${2}')
[IO.File]::WriteAllText((Join-Path $Output 'init.sql'), $init, (New-Object System.Text.UTF8Encoding $false))

Write-Host ''
Write-Host "Setup folder ready: $Output" -ForegroundColor Green
Get-ChildItem $Output -File | ForEach-Object { '  {0,12:N0}  {1}' -f $_.Length, $_.Name }
Write-Host ''
Write-Host "Copy this folder to the PC, then right-click install.cmd > Run as administrator."
