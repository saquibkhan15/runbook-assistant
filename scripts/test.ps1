# Runs the automated tests (unit + integration with a throwaway pgvector container and fake models).
. "$PSScriptRoot\common.ps1"
Update-SessionPath
if (-not (Start-DockerIfNeeded)) { throw 'Docker Desktop must be running for the integration tests.' }
& (Join-Path $Root 'mvnw.cmd') test
if ($LASTEXITCODE -ne 0) { throw 'Some tests failed. Send me the output above.' }
