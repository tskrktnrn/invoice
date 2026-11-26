@echo off
rem Invoice Manager - full installation on this PC: SQL Server + database, application (Java + Tomcat), daily backup.
rem Right-click > "Run as administrator". Safe to run again (what exists is kept; the application is updated).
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
rem Creates the database, applies the new schema migrations (after a backup), asks for the first administrator.
%PS% -File "%~dp0setup-database.ps1"
if errorlevel 1 goto failed

echo.
echo ===== 2/3  Application (Java, Tomcat, Windows service) =====
%PS% -File "%~dp0install-invoice.ps1" -WarPath "%WAR%"
if errorlevel 1 goto failed

echo.
echo ===== 3/3  Daily backup =====
rem Already installed: keep it as it is (installing it again would drop its second copy).
schtasks /query /tn "Invoice Manager - daily backup" >nul 2>&1
if not errorlevel 1 (
    echo The daily backup is already installed: kept.
    goto done
)
echo A backup on the same disk is lost with the disk. Give a second place for the copy: a network share
echo ^(\\server\share\InvoiceManager^), an external disk or a synced folder. Leave empty for none ^(NOT recommended^).
set "COPYTO="
set /p "COPYTO=Folder for the second copy: "
if defined COPYTO goto backup_copy
%PS% -File "%~dp0backup-invoice.ps1" -Register
if errorlevel 1 goto failed
goto done

:backup_copy
%PS% -File "%~dp0backup-invoice.ps1" -Register -CopyTo "%COPYTO%"
if errorlevel 1 goto failed

:done
echo.
echo Installation finished. Open the "Invoice Manager" shortcut on the desktop.
pause
exit /b 0

:failed
echo.
echo The installation stopped: read the messages above. Fix the cause, then run install.cmd again.
pause
exit /b 1
