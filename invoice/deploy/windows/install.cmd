@echo off
rem Invoice Manager - full installation on this PC: SQL Server + database, application (Java + Tomcat), daily backup.
rem Right-click > "Run as administrator". Safe to run again (what exists is kept; the application is redeployed).
setlocal
cd /d "%~dp0"

net session >nul 2>&1
if errorlevel 1 (
    echo This installation must be run as administrator: right-click install.cmd, then "Run as administrator".
    pause
    exit /b 1
)

set "WAR="
for %%W in ("%~dp0*.war") do set "WAR=%%~fW"
if not defined WAR (
    echo No .war file next to install.cmd.
    pause
    exit /b 1
)

rem Scripts only for these three runs: the execution policy of the PC is not changed.
set "PS=powershell.exe -NoProfile -ExecutionPolicy Bypass"

echo.
echo ===== 1/3  SQL Server and database =====
%PS% -File "%~dp0setup-database.ps1"
if errorlevel 1 goto failed

echo.
echo ===== 2/3  Application (Java, Tomcat, Windows service) =====
%PS% -File "%~dp0install-invoice.ps1" -WarPath "%WAR%"
if errorlevel 1 goto failed

echo.
echo ===== 3/3  Daily backup =====
%PS% -File "%~dp0backup-invoice.ps1" -Register
if errorlevel 1 goto failed

echo.
echo Installation finished. Open the "Invoice Manager" shortcut on the desktop.
pause
exit /b 0

:failed
echo.
echo The installation stopped: read the messages above. Fix the cause, then run install.cmd again.
pause
exit /b 1
