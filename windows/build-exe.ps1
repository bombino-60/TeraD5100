# Compila TeraD5100-Ricevitore.exe (WinForms, .NET Framework 4.x, nessuna dipendenza esterna)
# Uso: powershell -ExecutionPolicy Bypass -File windows\build-exe.ps1   (dalla cartella del progetto)
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$projectDir = Split-Path -Parent $here
$distDir = Join-Path $projectDir 'dist'
New-Item -ItemType Directory -Force -Path $distDir | Out-Null

$cscCandidates = @(
    (Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'),
    (Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe')
)
$csc = $cscCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $csc) { throw 'csc.exe (.NET Framework 4.x) non trovato.' }

$out = Join-Path $distDir 'TeraD5100-Ricevitore.exe'
$src = Join-Path $here 'TeraD5100Receiver.cs'
$ico = Join-Path $here 'app.ico'
$manifest = Join-Path $here 'app.manifest'

& $csc /nologo /target:winexe /optimize+ /codepage:65001 /utf8output "/out:$out" "/win32icon:$ico" "/win32manifest:$manifest" /r:System.Windows.Forms.dll /r:System.Drawing.dll $src
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$size = [math]::Round((Get-Item $out).Length / 1KB)
Write-Host "EXE generato: $out ($size KB)"
