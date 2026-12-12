@echo off
rem FreeLumenOS setup for Windows.
rem
rem   freelumenos-setup.bat [projector-ip]            install / finish setup
rem   freelumenos-setup.bat restore [projector-ip]    back to the stock system (MagCubic)
rem
rem Install the FreeLumenOS APK on the projector first (its "Upload APK from phone" page), or leave
rem FreeLumenOS-v*.apk next to this script and it is installed over ADB. Then this script:
rem backs up the projector, makes FreeLumenOS the home screen, disables the stock Chinese system
rem (MagCubic launcher with Baidu statistics, Chinese OTA updater, OfficeSuite, BrowseHere, Music),
rem reboots and checks everything. Nothing is uninstalled: "restore" puts it all back.
rem Tested on the Allwinner H713 MagCubic projector (Android 14). Same steps as PROMPT.md.
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"

set "FL=com.ren0x.freelumenos"
set "STOCK=com.htc.magcubicos"
set "DEBLOAT=com.htc.htcotaupdate com.mobisystems.office com.tcl.browser com.android.music com.htc.storeos com.htc.clearmemory com.hisilicon.explorer"

set "MODE=setup"
set "IP=%~1"
if /i "%~1"=="restore" (
  set "MODE=restore"
  set "IP=%~2"
)

rem ------------------------------------------------------------------ adb
echo.
echo ==^> Looking for adb
if defined ADB (
  rem set ADB=C:\path\to\adb.exe before running to use your own
  echo     using ADB=%ADB%
) else if exist "platform-tools\adb.exe" (
  set "ADB=platform-tools\adb.exe"
) else (
  where adb >nul 2>&1
  if !errorlevel! equ 0 (
    set "ADB=adb"
  ) else (
    echo     downloading Google's platform-tools...
    curl -fsSL -o platform-tools.zip https://dl.google.com/android/repository/platform-tools-latest-windows.zip || goto :fail_download
    tar -xf platform-tools.zip || goto :fail_download
    del platform-tools.zip
    set "ADB=platform-tools\adb.exe"
  )
)
echo     OK  %ADB%

rem ------------------------------------------------------------------ connect
if "%IP%"=="" set /p "IP=    Projector IP address (Settings > Network on the projector): "
if "%IP%"=="" goto :fail_ip
set "SERIAL=%IP%:5555"
echo.
echo ==^> Connecting to %SERIAL%
"%ADB%" connect %SERIAL% >nul 2>&1
call :connected
if "!CONNECTED!"=="1" goto :is_connected
echo     Not connected yet. Pair this computer once:
echo       - FreeLumenOS installed: Settings ^> Pair a computer
echo       - not yet: open HY300 ADB Opener on the projector, then Developer options ^> Wireless debugging
echo     'Pair device with pairing code' shows an IP:port and a 6-digit code.
set /p "PAIR=    Pairing IP:port: "
set /p "CODE=    Pairing code: "
"%ADB%" pair %PAIR% %CODE% || goto :fail_connect
"%ADB%" connect %SERIAL% >nul 2>&1
call :connected
if "!CONNECTED!"=="1" goto :is_connected
rem before FreeLumenOS fixes the port, Wireless debugging uses a random one
set "PORT="
for /f "tokens=3" %%a in ('"%ADB%" mdns services 2^>nul ^| findstr /c:"_adb-tls-connect"') do (
  for /f "tokens=2 delims=:" %%p in ("%%a") do if not defined PORT set "PORT=%%p"
)
if not defined PORT set /p "PORT=    Connect port (Wireless debugging screen, 'IP address & Port'): "
set "SERIAL=%IP%:%PORT%"
"%ADB%" connect %SERIAL% >nul 2>&1
call :connected
if not "!CONNECTED!"=="1" goto :fail_connect
:is_connected
echo     OK  connected to %SERIAL%

if "%MODE%"=="restore" goto :restore

rem ------------------------------------------------------------------ check the projector
echo.
echo ==^> Checking the projector
call :sh "getprop ro.board.platform" PLATFORM
call :sh "getprop ro.build.version.sdk" SDK
call :sh "getprop ro.product.model" MODEL
call :sh "pm path %STOCK% | grep -m1 -c package:" HASSTOCK
echo     platform=%PLATFORM%  android-sdk=%SDK%  model=%MODEL%
set "MATCH=1"
if not "%PLATFORM%"=="hermes" set "MATCH=0"
if not "%SDK%"=="34" set "MATCH=0"
if not "%HASSTOCK%"=="1" set "MATCH=0"
if "%MATCH%"=="1" (
  echo     OK  Allwinner H713 with MagCubic OS, Android 14
) else (
  echo     **  This is not the projector FreeLumenOS was tested on ^(Allwinner H713 with MagCubic OS, Android 14^).
  choice /c YN /n /m "    Continue anyway? [Y/N] "
  if errorlevel 2 exit /b 1
)

rem ------------------------------------------------------------------ FreeLumenOS installed?
echo.
echo ==^> FreeLumenOS
call :sh "pm path %FL% | grep -m1 -c package:" HASFL
if not "%HASFL%"=="1" (
  set "APK="
  for %%f in (FreeLumenOS-v*.apk) do set "APK=%%f"
  if not defined APK goto :fail_noapk
  echo     installing !APK!...
  "%ADB%" -s %SERIAL% push "!APK!" /data/local/tmp/freelumenos.apk >nul || goto :fail_install
  call :sh "pm install -r /data/local/tmp/freelumenos.apk" OUT
  call :sh "rm -f /data/local/tmp/freelumenos.apk" IGNORE
  echo !OUT! | findstr /c:"Success" >nul || goto :fail_install
)
call :sh "dumpsys package %FL% | grep -m1 -c appId=1000" SYSAPP
if not "%SYSAPP%"=="1" goto :fail_sysapp
call :sh "dumpsys package %FL% | grep -m1 -o 'versionName=[^ ]*' | cut -d= -f2" VERSION
echo     OK  FreeLumenOS %VERSION%, system app

rem ------------------------------------------------------------------ backup
for /f %%d in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmm"') do set "STAMP=%%d"
set "BK=backup-%STAMP%"
echo.
echo ==^> Backing up to %BK%\
mkdir "%BK%" 2>nul
"%ADB%" -s %SERIAL% shell getprop > "%BK%\getprop.txt"
"%ADB%" -s %SERIAL% shell pm list packages -f > "%BK%\packages-all.txt"
"%ADB%" -s %SERIAL% shell pm list packages -d > "%BK%\packages-disabled.txt"
for %%n in (global secure system) do "%ADB%" -s %SERIAL% shell settings list %%n > "%BK%\settings-%%n.txt"
findstr /r /c:"persist\.htc\." /c:"persist\.sys\.zoom" /c:"persist\.sys\.tpry" /c:"persist\.sys\.keystone" /c:"persist\.sys\.panelvalue" /c:"persist\.sys\.vafocus" "%BK%\getprop.txt" > "%BK%\projector-props.txt"
echo     OK  saved

rem ------------------------------------------------------------------ home screen
echo.
echo ==^> Making FreeLumenOS the home screen
call :sh "cmd package set-home-activity %FL%/.HomeActivity" IGNORE
call :sh "am start -W -n %FL%/.RestoreStockActivity --ez claim true" IGNORE
call :sh "am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n %FL%/.HomeActivity" IGNORE
call :wait 3
call :sh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | grep -m1 -c %FL%" ISHOME
if not "%ISHOME%"=="1" goto :fail_home
echo     OK  home screen, remote buttons and wireless ADB on port 5555

rem ------------------------------------------------------------------ remove the Chinese system
echo.
echo ==^> Removing the stock Chinese system
type nul > "%BK%\disabled-by-setup.txt"
for %%p in (%DEBLOAT% %STOCK%) do call :disable %%p

rem ------------------------------------------------------------------ reboot and verify
echo.
echo ==^> Rebooting (Android saves package state ~10 s after a change)
call :wait 15
call :sh "reboot" IGNORE
"%ADB%" disconnect %SERIAL% >nul 2>&1
call :wait 25
set "SERIAL=%IP%:5555"
for /l %%i in (1,1,30) do (
  "%ADB%" connect !SERIAL! >nul 2>&1
  call :connected
  if "!CONNECTED!"=="1" goto :back
  call :wait 4
)
echo     **  The projector did not come back on %SERIAL%. Check it boots into FreeLumenOS and run this again.
exit /b 1
:back
call :wait 15
call :sh "dumpsys activity activities | grep -m1 topResumedActivity | grep -m1 -c %FL%" BOOTED
set "FAILED=0"
if "%BOOTED%"=="1" (echo     OK  boots into FreeLumenOS) else (echo     **  FreeLumenOS is not on screen after the reboot& set "FAILED=1")
set "BACK=0"
for /f %%p in (%BK%\disabled-by-setup.txt) do (
  call :sh "pm list packages -d | grep -m1 -cx package:%%p" STILL
  if not "!STILL!"=="1" (echo     **  %%p came back after the reboot& set "BACK=1"& set "FAILED=1")
)
if "%BACK%"=="0" echo     OK  the stock system stays disabled
echo.
if "%FAILED%"=="1" (
  echo ==^> Something did not stick. Run this script again; if it happens twice, open an issue on GitHub.
  exit /b 1
)
echo ==^> Done. FreeLumenOS is installed and the Chinese system is gone.
echo     Language: Settings ^> FreeLumenOS language. Updates install by themselves from GitHub.
echo     Undo everything: freelumenos-setup.bat restore %IP%
exit /b 0

rem ------------------------------------------------------------------ restore
:restore
echo.
echo ==^> Back to the stock system
for %%p in (%STOCK% %DEBLOAT%) do (
  call :sh "pm enable --user 0 %%p" IGNORE
  echo     OK  enabled %%p
)
call :sh "pm path %FL% | grep -m1 -c package:" HASFL
if "%HASFL%"=="1" (
  call :sh "am start -W -n %FL%/.RestoreStockActivity" IGNORE
  echo     OK  FreeLumenOS gave back MagCubic's home screen and the remote's buttons
)
call :sh "cmd package set-home-activity %STOCK%/.activity.MainActivity" IGNORE
choice /c YN /n /m "    Uninstall FreeLumenOS too? [Y/N] "
if not errorlevel 2 (
  call :sh "pm uninstall %FL%" IGNORE
  echo     OK  FreeLumenOS uninstalled
)
choice /c YN /n /m "    Reboot now? [Y/N] "
if not errorlevel 2 call :sh "reboot" IGNORE
echo.
echo ==^> Done: the projector is back to MagCubic OS.
exit /b 0

rem ------------------------------------------------------------------ helpers
:wait
rem "timeout" refuses to run without an interactive console; ping waits anywhere (N+1 pings = N s)
set /a "FLWAIT=%~1+1"
ping -n %FLWAIT% 127.0.0.1 >nul
exit /b 0

:connected
set "CONNECTED=0"
for /f %%s in ('"%ADB%" -s %SERIAL% get-state 2^>nul') do if "%%s"=="device" set "CONNECTED=1"
exit /b 0

:sh
rem call :sh "command" VAR   runs it on the projector, first output line into VAR.
rem The command goes through a temp file into adb shell's stdin, so cmd never sees its | or >.
set "FLCMD=%~1"
(echo(!FLCMD!)>"%TEMP%\freelumenos-cmd.txt"
"%ADB%" -s %SERIAL% shell < "%TEMP%\freelumenos-cmd.txt" > "%TEMP%\freelumenos-out.txt" 2>nul
set "%~2="
for /f "usebackq delims=" %%o in ("%TEMP%\freelumenos-out.txt") do if not defined %~2 set "%~2=%%o"
exit /b 0

:disable
call :sh "pm path %1 | grep -m1 -c package:" PRESENT
if not "%PRESENT%"=="1" (
  echo     --  %1 not on this projector
  exit /b 0
)
call :sh "pm disable-user --user 0 %1" IGNORE
call :sh "pm list packages -d | grep -m1 -cx package:%1" DONE
if "%DONE%"=="1" (
  echo     OK  disabled %1
  echo %1>> "%BK%\disabled-by-setup.txt"
) else (
  echo     **  could not disable %1
)
exit /b 0

:fail_download
echo     **  Could not download platform-tools. Download https://dl.google.com/android/repository/platform-tools-latest-windows.zip and unzip it next to this script.
exit /b 1
:fail_ip
echo     **  No IP address.
exit /b 1
:fail_connect
echo     **  Cannot connect to the projector.
exit /b 1
:fail_noapk
echo     **  FreeLumenOS is not installed. Install the APK on the projector, or put FreeLumenOS-v*.apk next to this script.
exit /b 1
:fail_install
echo     **  Install failed: %OUT%
echo         INSTALL_FAILED_SHARED_USER_INCOMPATIBLE = this firmware is not signed with the AOSP test key.
exit /b 1
:fail_sysapp
echo     **  FreeLumenOS is installed but not running as a system app.
exit /b 1
:fail_home
echo     **  FreeLumenOS did not become the home screen.
exit /b 1
