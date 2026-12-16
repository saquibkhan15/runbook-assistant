# One-time setup. Safe to run again: it skips anything already installed.
# Installs (via winget): Microsoft Build of OpenJDK 21, Ollama, Docker Desktop. Enables WSL if needed.
# Then downloads the two models and the database image, and builds the app.
. "$PSScriptRoot\common.ps1"
Update-SessionPath

function Install-WithWinget([string]$id, [string]$label) {
    Write-Host "  Installing $label with winget (accept any Windows prompts)..."
    & winget install --id $id --exact --silent --accept-package-agreements --accept-source-agreements
    if ($LASTEXITCODE -ne 0 -and $LASTEXITCODE -ne -1978335189) {   # -1978335189 = already installed
        throw "winget could not install $label (exit $LASTEXITCODE). Run scripts\check.cmd and send me diagnostics.txt."
    }
    Update-SessionPath
}

if (-not (Test-Command 'winget')) { throw 'winget is missing. Install "App Installer" from the Microsoft Store, then re-run setup.' }

Write-Step '1/6 Java 21'
if ((Get-JavaMajor) -ge $Pinned.JavaMajor) { Write-Ok "Java $(Get-JavaMajor) already installed" }
else { Install-WithWinget 'Microsoft.OpenJDK.21' 'Java 21'; Write-Ok "Java $(Get-JavaMajor)" }

Write-Step '2/6 WSL (required by Docker Desktop)'
$needReboot = $false
if ((Invoke-Quiet 'wsl --status').Code -eq 0) { Write-Ok 'WSL available' }
else {
    Write-Host '  Enabling WSL. This needs administrator rights (accept the prompt)...'
    Start-Process -FilePath 'wsl.exe' -ArgumentList '--install --no-distribution' -Verb RunAs -Wait
    $needReboot = $true
    Write-Warn2 'WSL was just enabled. Windows must restart before Docker Desktop can run.'
}

Write-Step '3/6 Docker Desktop'
if (Test-Command 'docker') { Write-Ok 'Docker Desktop already installed' }
else { Install-WithWinget 'Docker.DockerDesktop' 'Docker Desktop'; $needReboot = $true }

Write-Step '4/6 Ollama'
if (Test-Command 'ollama') { Write-Ok 'Ollama already installed' }
else { Install-WithWinget 'Ollama.Ollama' 'Ollama' }

if ($needReboot) {
    Write-Host ''
    Write-Warn2 'Please RESTART Windows now, open Docker Desktop once (accept its terms, skip sign-in), then run scripts\setup.cmd again.'
    exit 0
}

Write-Step '5/6 Models and database image (about 3.6 GB download)'
if (-not (Start-OllamaIfNeeded)) { throw 'Ollama is installed but not running. Start "Ollama" from the Start menu and re-run setup.' }
& ollama pull $Pinned.EmbedModel
if ($LASTEXITCODE -ne 0) { throw "Could not download $($Pinned.EmbedModel). Check your internet connection and re-run." }
& ollama pull $Pinned.ChatModel
if ($LASTEXITCODE -ne 0) { throw "Could not download $($Pinned.ChatModel). Check your internet connection and re-run." }
if (-not (Start-DockerIfNeeded)) { throw 'Docker Desktop is not running. Open it from the Start menu, wait for "Engine running", then re-run setup.' }
& docker pull $Pinned.PostgresImage
if ($LASTEXITCODE -ne 0) { throw 'Could not download the database image.' }

Write-Step '6/6 Build'
Build-AppIfNeeded -Force | Out-Null
Write-Ok 'Application built'

Write-Step 'Final check'
& "$PSScriptRoot\check.ps1"
Write-Host "`nSetup finished. Next: scripts\start.cmd" -ForegroundColor Green
