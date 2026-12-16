# Windows setup and run guide

Tested target: Windows 11, 32 GB RAM, no GPU needed. All commands are run from the project folder in **Command Prompt** or **PowerShell**. Every script is a `.cmd` file you can also double-click.

## 0. Unzip
Unzip `runbook-assistant.zip` to a short path, for example `C:\dev\runbook-assistant`. Open a terminal there (in File Explorer: type `cmd` in the address bar and press Enter).

## 1. Check what is already installed (1 minute)
```
scripts\check.cmd
```
It prints PASS / WARN / FAIL for each requirement and saves `diagnostics.txt`. You do not need to interpret it: paste the file to Claude if anything fails.

## 2. Install everything (about 30-45 minutes, mostly downloads)
```
scripts\setup.cmd
```
It installs, only if missing, using `winget`:

| Tool | Version | Why |
|---|---|---|
| Microsoft Build of OpenJDK | 21 | Runs the app |
| WSL 2 | current | Required by Docker Desktop |
| Docker Desktop | current | Runs PostgreSQL + pgvector |
| Ollama | 0.12 or newer (developed with 0.40.22) | Runs the local models |

Then it downloads `nomic-embed-text` (274 MB), `qwen3.5:4b` (3.3 GB) and `pgvector/pgvector:0.8.1-pg17`, and builds the app with the included Maven wrapper (Maven 3.9.11; no separate Maven install).

**If it asks you to restart:** restart Windows, open **Docker Desktop** once from the Start menu (accept the terms; you can skip sign-in), wait until it shows "Engine running", then run `scripts\setup.cmd` again. It continues where it stopped.

## 3. Run
```
scripts\start.cmd
```
The first start indexes the runbooks and loads the models (about a minute). The browser opens at http://localhost:8080. Keep the window open; press Ctrl+C to stop.

## 4. Evaluate
```
scripts\eval.cmd
```
Runs the 33 held-out questions through the real model (roughly 15-25 minutes on a laptop CPU; the laptop can be used for light work meanwhile). The report is written to `eval-results\`. Send Claude the newest `.md` file.

Quick retrieval-only baseline (under a minute): `scripts\eval.cmd -Mode RETRIEVAL_ONLY`

## 5. Stop
```
scripts\stop.cmd
```
Stops the database container and unloads the model from memory. Nothing keeps running in the background except the Ollama tray app, which uses no memory when no model is loaded.

## Tests (optional)
```
scripts\test.cmd
```
Runs 34 automated tests. Docker Desktop must be running.

## Troubleshooting

| Symptom | What to do |
|---|---|
| `winget is missing` | Install "App Installer" from the Microsoft Store |
| Docker: "WSL needs updating" | Run `wsl --update` in an administrator terminal, then restart Docker Desktop |
| Docker Desktop never shows "Engine running" | Restart Windows; in BIOS, virtualisation must be enabled (it is on by default on Latitude laptops) |
| Port 8080 or 5433 already in use | `scripts\check.cmd` shows which program uses it; close it, or tell Claude |
| Answers take over 60 seconds | Close browsers with many tabs and IDEs; check RAM free in `scripts\check.cmd` |
| Error mentioning Ollama in the browser | Start "Ollama" from the Start menu, then retry |
| Anything else | Run `scripts\check.cmd` and send `diagnostics.txt` plus the last lines of the window |
