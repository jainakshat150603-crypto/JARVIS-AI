Set-Location "$PSScriptRoot/../backend"
py -3.12 -m venv .venv
& ./.venv/Scripts/python.exe -m pip install -r requirements.txt
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
& ./.venv/Scripts/python.exe -m compileall -q app
Write-Host "Backend setup complete. Activate .venv and run uvicorn app.main:app --reload"
