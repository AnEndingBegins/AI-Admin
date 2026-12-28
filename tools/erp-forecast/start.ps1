param(
    [ValidateRange(1, 65535)][int]$Port = 18765
)
$ErrorActionPreference = 'Stop'
$python = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
if (!(Test-Path -LiteralPath $python -PathType Leaf)) {
    throw "Install dependencies into the project .venv first. See README.md."
}
$env:PYTHONUNBUFFERED = '1'
Push-Location -LiteralPath $PSScriptRoot
try {
    & $python -m uvicorn forecast_service.api:app --host 127.0.0.1 --port $Port --workers 1 --ws none
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
