# Prerequisite checker. Prints PASS/WARN/FAIL for every requirement and saves the output to
# diagnostics.txt so it can be pasted back without interpretation.
. "$PSScriptRoot\common.ps1"
$ErrorActionPreference = 'Continue'
Update-SessionPath
$lines = New-Object System.Collections.Generic.List[string]
function Add([string]$status, [string]$name, [string]$detail, [string]$fix = '') {
    $line = '{0,-5} {1,-28} {2}' -f $status, $name, $detail
    if ($fix -and $status -ne 'PASS') { $line += "`n      fix: $fix" }
    $lines.Add($line)
    $color = @{ PASS = 'Green'; WARN = 'Yellow'; FAIL = 'Red'; INFO = 'Gray' }[$status]
    Write-Host $line -ForegroundColor $color
}

Write-Host "=== Runbook Assistant diagnostics $(Get-Date -Format 'yyyy-MM-dd HH:mm') ==="

# Machine
$os = Get-CimInstance Win32_OperatingSystem
$cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
$totalGb = [math]::Round($os.TotalVisibleMemorySize / 1MB, 1)
$freeGb = [math]::Round($os.FreePhysicalMemory / 1MB, 1)
Add 'INFO' 'Windows' "$($os.Caption) build $($os.BuildNumber)"
Add 'INFO' 'CPU' "$($cpu.Name.Trim()) ($($cpu.NumberOfCores) cores / $($cpu.NumberOfLogicalProcessors) threads)"
if ($totalGb -ge 15) { Add 'PASS' 'RAM total' "$totalGb GB" } else { Add 'WARN' 'RAM total' "$totalGb GB" 'At least 16 GB recommended' }
if ($freeGb -ge 6) { Add 'PASS' 'RAM free now' "$freeGb GB" } else { Add 'WARN' 'RAM free now' "$freeGb GB" 'Close browsers/IDEs: the model needs about 4-5 GB' }
$drive = Get-PSDrive -Name ($Root.Substring(0, 1))
$diskGb = [math]::Round($drive.Free / 1GB, 1)
if ($diskGb -ge 15) { Add 'PASS' 'Disk free' "$diskGb GB" } else { Add 'WARN' 'Disk free' "$diskGb GB" 'Need about 10 GB for Docker image, models and build' }
$gpu = (Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name }) -join ', '
Add 'INFO' 'GPU' $gpu

# Virtualisation / WSL (needed by Docker Desktop)
$wsl = Invoke-Quiet 'wsl --status'
if ($wsl.Code -eq 0) { Add 'PASS' 'WSL' 'installed' } else { Add 'FAIL' 'WSL' 'not installed or not enabled' 'Run scripts\setup.cmd (it runs "wsl --install"), then restart Windows' }

# Java
$jm = Get-JavaMajor
if ($jm -ge $Pinned.JavaMajor) { Add 'PASS' 'Java' "major version $jm" } elseif ($jm -gt 0) { Add 'FAIL' 'Java' "major version $jm (need 21+)" 'Run scripts\setup.cmd' } else { Add 'FAIL' 'Java' 'not found' 'Run scripts\setup.cmd' }

# Docker
if (Test-Command 'docker') {
    if (Test-DockerRunning) {
        $v = (Invoke-Quiet 'docker version --format "{{.Server.Version}}"').Output
        Add 'PASS' 'Docker engine' "running ($v)"
        $img = Invoke-Quiet "docker image inspect $($Pinned.PostgresImage) --format ok"
        if ($img.Code -eq 0) { Add 'PASS' 'pgvector image' $Pinned.PostgresImage } else { Add 'WARN' 'pgvector image' 'not pulled yet' 'scripts\setup.cmd or scripts\start.cmd pulls it' }
        $ps = Invoke-Quiet 'docker ps --filter name=runbook-assistant-db --format "{{.Status}}"'
        if ($ps.Output) { Add 'PASS' 'Database container' $ps.Output } else { Add 'INFO' 'Database container' 'not running (scripts\start.cmd starts it)' }
    } else { Add 'FAIL' 'Docker engine' 'installed but not running' 'Open Docker Desktop from the Start menu and wait for "Engine running"' }
} else { Add 'FAIL' 'Docker' 'not installed' 'Run scripts\setup.cmd' }

# Ollama
if (Test-Command 'ollama') {
    $ov = Invoke-Quiet 'ollama --version'
    $verText = if ($ov.Output -match '(\d+\.\d+\.\d+)') { $Matches[1] } else { 'unknown' }
    if ($verText -ne 'unknown' -and [version]$verText -lt $Pinned.OllamaMinVersion) { Add 'FAIL' 'Ollama' "version $verText" "Update Ollama (need $($Pinned.OllamaMinVersion)+): scripts\setup.cmd" } else { Add 'PASS' 'Ollama' "version $verText" }
    if (Start-OllamaIfNeeded) {
        Add 'PASS' 'Ollama server' 'reachable on port 11434'
        $tags = (Invoke-RestMethod -Uri 'http://localhost:11434/api/tags' -TimeoutSec 5).models
        foreach ($m in @(@($Pinned.ChatModel, $Pinned.ChatModelId), @("$($Pinned.EmbedModel):latest", $Pinned.EmbedModelId))) {
            $found = $tags | Where-Object { $_.name -eq $m[0] } | Select-Object -First 1
            if (-not $found) { Add 'FAIL' "Model $($m[0])" 'not downloaded' 'Run scripts\setup.cmd' }
            elseif ($found.digest.StartsWith($m[1])) { Add 'PASS' "Model $($m[0])" "id $($m[1]) (matches tested version)" }
            else { Add 'WARN' "Model $($m[0])" "id $($found.digest.Substring(0,12)) differs from tested $($m[1])" 'Usually fine; results may differ slightly from the documented run' }
        }
    } else { Add 'FAIL' 'Ollama server' 'not reachable' 'Start "Ollama" from the Start menu, then re-run this check' }
} else { Add 'FAIL' 'Ollama' 'not installed' 'Run scripts\setup.cmd' }

# Ports
foreach ($p in @(8080, 5433, 11434)) {
    $c = Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($c) {
        $proc = (Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue).ProcessName
        Add 'INFO' "Port $p" "in use by $proc"
    } else { Add 'INFO' "Port $p" 'free' }
}

# App
$jar = Get-AppJar
if ($jar) { Add 'PASS' 'Application build' $jar.Name } else { Add 'INFO' 'Application build' 'not built yet (scripts\start.cmd builds it)' }
try {
    $h = Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health' -TimeoutSec 3
    Add 'PASS' 'App running' "health $($h.status)"
} catch { Add 'INFO' 'App running' 'no (start it with scripts\start.cmd)' }

$fails = ($lines | Where-Object { $_.StartsWith('FAIL') }).Count
Write-Host ''
if ($fails -eq 0) { Write-Host 'All required checks passed.' -ForegroundColor Green } else { Write-Host "$fails required check(s) failed. See the 'fix:' lines above." -ForegroundColor Red }
$out = Join-Path $Root 'diagnostics.txt'
$lines | Set-Content -Path $out -Encoding UTF8
Write-Host "Saved to $out. If anything failed, paste that file's contents to Claude."
