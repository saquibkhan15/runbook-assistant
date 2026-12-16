# Stops the database container and unloads the model from memory. Data is kept for next time.
. "$PSScriptRoot\common.ps1"
Update-SessionPath
if (Test-DockerRunning) { & docker compose stop; Write-Ok 'Database stopped' }
if (Test-OllamaRunning) {
    & ollama stop $Pinned.ChatModel 2>$null
    Write-Ok 'Model unloaded from memory (Ollama itself keeps running in the tray; quit it there if you like)'
}
