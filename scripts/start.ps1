# Starts the database, checks Ollama, builds the app if needed, and runs it at http://localhost:8080
. "$PSScriptRoot\common.ps1"
Update-SessionPath

Write-Step 'Checking Ollama'
if (-not (Start-OllamaIfNeeded)) { throw 'Ollama is not running. Start "Ollama" from the Start menu, then run scripts\start.cmd again.' }
Write-Ok 'Ollama is running'

Start-Database
$jar = Build-AppIfNeeded

Write-Step 'Starting the app (first start indexes the runbooks and loads the models: about 1 minute)'
Write-Host '  The browser opens automatically when the app is ready. Press Ctrl+C in this window to stop the app.'
Start-Job -ScriptBlock {
    for ($i = 0; $i -lt 120; $i++) {
        Start-Sleep -Seconds 2
        try { Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health' -TimeoutSec 2 | Out-Null; Start-Process 'http://localhost:8080'; break } catch {}
    }
} | Out-Null
& java -jar $jar.FullName
