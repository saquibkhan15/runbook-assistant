# Runs the evaluation against the real local model and writes a report to eval-results\
#   scripts\eval.cmd                      -> held-out set, real model (about 15-25 minutes on a laptop CPU)
#   scripts\eval.cmd -Mode RETRIEVAL_ONLY -> held-out set, retrieval only (under a minute)
#   scripts\eval.cmd -Set dev             -> development set (used for tuning only)
param(
    [ValidateSet('heldout', 'dev')][string]$Set = 'heldout',
    [ValidateSet('FULL', 'RETRIEVAL_ONLY')][string]$Mode = 'FULL'
)
. "$PSScriptRoot\common.ps1"
Update-SessionPath
# Both modes need Ollama: questions (and any re-indexed documents) are embedded by nomic-embed-text.
if (-not (Start-OllamaIfNeeded)) { throw 'Ollama is not running. Start "Ollama" from the Start menu.' }
Start-Database
$jar = Build-AppIfNeeded
Write-Step "Evaluating $Set set in $Mode mode"
& java -jar $jar.FullName `
    --spring.main.web-application-type=none `
    --assistant.eval.enabled=true `
    --assistant.ingest-on-startup=false `
    --assistant.ollama.warm-up=false `
    "--assistant.eval.questions-file=eval/$Set-questions.json" `
    "--assistant.eval.mode=$Mode"
if ($LASTEXITCODE -ne 0) { throw 'Evaluation failed. Send me the last 40 lines shown above.' }
Write-Host "`nDone. Send Claude the newest .md file in eval-results\ (or paste the Summary and Latency sections)." -ForegroundColor Green
