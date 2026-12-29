@echo off
setlocal
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
  echo [ERRORE] Node.js non trovato nel PATH.
  echo Installa Node.js da https://nodejs.org e riprova.
  pause
  exit /b 1
)

netstat -ano | findstr /R /C:":8080 .*LISTENING" >nul
if not errorlevel 1 (
  echo Server TeraD5100 gia attivo sulla porta 8080.
  echo Apri dal telefono: http://192.168.1.39:8080/
  pause
  exit /b 0
)

echo Avvio del server TeraD5100 (APK + PDF) sulla porta 8080...
echo Lascia aperta questa finestra finche vuoi scaricare dal telefono.
echo Premi CTRL+C per fermare il server.
echo.
node "tools\serve-apk.mjs" --port 8080
if errorlevel 1 (
  echo.
  echo [ERRORE] Il server si e chiuso in modo anomalo.
  pause
)
endlocal
