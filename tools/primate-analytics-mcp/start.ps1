$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$listener = Get-NetTCPConnection -LocalPort 18787 -State Listen -ErrorAction SilentlyContinue
if ($listener) {
    Write-Output 'MCP is already listening at http://127.0.0.1:18787/mcp'
    exit 0
}
$python = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
$server = Join-Path $PSScriptRoot 'server.py'
$stdout = Join-Path $PSScriptRoot 'server.log'
$stderr = Join-Path $PSScriptRoot 'server-error.log'
Start-Process -FilePath $python -ArgumentList @($server) -WorkingDirectory $repo -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError $stderr | Out-Null
for ($i = 0; $i -lt 20; $i++) {
    Start-Sleep -Milliseconds 500
    if (Get-NetTCPConnection -LocalPort 18787 -State Listen -ErrorAction SilentlyContinue) {
        Write-Output 'MCP is listening at http://127.0.0.1:18787/mcp'
        exit 0
    }
}
throw "MCP did not start. Check $stderr"
