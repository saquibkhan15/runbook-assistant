# Shared helpers for the Windows scripts. Compatible with Windows PowerShell 5.1 and PowerShell 7.
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

# Pinned / expected versions (see docs/setup-windows.md)
$Pinned = @{
    JavaMajor        = 21
    OllamaMinVersion = [version]'0.12.0'
    ChatModel        = 'qwen3.5:4b'
    ChatModelId      = 'd8b0f5e9760c'   # ID verified during development, 15 Dec 2026
    EmbedModel       = 'nomic-embed-text'
    EmbedModelId     = '0a109f422b47'
    PostgresImage    = 'pgvector/pgvector:0.8.1-pg17'
}

function Write-Step($text) { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Write-Ok($text)   { Write-Host "  [OK]   $text" -ForegroundColor Green }
function Write-Warn2($text){ Write-Host "  [WARN] $text" -ForegroundColor Yellow }
function Write-Fail($text) { Write-Host "  [FAIL] $text" -ForegroundColor Red }

function Update-SessionPath {
    # winget installs update PATH in the registry; reload it so this window sees new tools.
    $machine = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $user = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machine;$user"
    $ollamaDir = Join-Path $env:LOCALAPPDATA 'Programs\Ollama'
    if ((Test-Path $ollamaDir) -and ($env:Path -notlike "*$ollamaDir*")) { $env:Path += ";$ollamaDir" }
    # Prefer a JDK 21 if one is installed, even when an older Java is first on PATH.
    $jdk = Get-ChildItem -Path 'C:\Program Files\Microsoft', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Java' `
        -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName; $env:Path = (Join-Path $jdk.FullName 'bin') + ";$env:Path" }
    $dockerDir = 'C:\Program Files\Docker\Docker\resources\bin'
    if ((Test-Path $dockerDir) -and ($env:Path -notlike "*$dockerDir*")) { $env:Path += ";$dockerDir" }
}

function Test-Command($name) { return [bool](Get-Command $name -ErrorAction SilentlyContinue) }

function Invoke-Quiet([string]$command) {
    # Runs a native command through cmd so stderr output never becomes a PowerShell error.
    $output = cmd /c "$command 2>&1"
    return @{ Code = $LASTEXITCODE; Output = ($output -join "`n") }
}

function Get-JavaMajor {
    if (-not (Test-Command 'java')) { return 0 }
    $r = Invoke-Quiet 'java -version'
    if ($r.Output -match 'version "(\d+)') { return [int]$Matches[1] }
    return 0
}

function Test-DockerRunning {
    if (-not (Test-Command 'docker')) { return $false }
    $r = Invoke-Quiet 'docker info --format "{{.ServerVersion}}"'
    return ($r.Code -eq 0)
}

function Test-OllamaRunning {
    try {
        Invoke-RestMethod -Uri 'http://localhost:11434/api/version' -TimeoutSec 3 | Out-Null
        return $true
    } catch { return $false }
}

function Start-OllamaIfNeeded {
    if (Test-OllamaRunning) { return $true }
    if (-not (Test-Command 'ollama')) { return $false }
    Start-Process -FilePath 'ollama' -ArgumentList 'serve' -WindowStyle Hidden | Out-Null
    for ($i = 0; $i -lt 20; $i++) { Start-Sleep -Seconds 1; if (Test-OllamaRunning) { return $true } }
    return $false
}

function Start-DockerIfNeeded {
    if (Test-DockerRunning) { return $true }
    $exe = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path $exe)) { return $false }
    Write-Host '  Starting Docker Desktop (this can take 1-2 minutes)...'
    Start-Process -FilePath $exe | Out-Null
    for ($i = 0; $i -lt 60; $i++) { Start-Sleep -Seconds 3; if (Test-DockerRunning) { return $true } }
    return $false
}

function Get-AppJar {
    # Newest jar wins, so an old build left in target\ is never used by mistake.
    $jar = Get-ChildItem -Path (Join-Path $Root 'target') -Filter 'runbook-assistant-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike '*.original' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    return $jar
}

function Build-AppIfNeeded([switch]$Force) {
    # Always rebuild: Maven is incremental, so this takes seconds when nothing changed, and it guarantees
    # that start/eval run the current source rather than a stale jar.
    Write-Step 'Building the application (first build downloads dependencies, about 2-5 minutes)'
    & (Join-Path $Root 'mvnw.cmd') -q clean -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw 'Build failed. If the app is running in another window, stop it with Ctrl+C and retry. Otherwise run scripts\check.cmd and send me the output.' }
    return Get-AppJar
}

function Start-Database {
    Write-Step 'Starting PostgreSQL + pgvector (Docker)'
    if (-not (Start-DockerIfNeeded)) { throw 'Docker Desktop is not running. Start it from the Start menu, wait for "Engine running", then retry.' }
    & docker compose up -d --wait
    if ($LASTEXITCODE -ne 0) { throw 'Could not start the database container. Run scripts\check.cmd and send me the output.' }
    Write-Ok 'Database is up on port 5433'
}
