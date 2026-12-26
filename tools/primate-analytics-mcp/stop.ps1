$ErrorActionPreference = 'Stop'
$listeners = Get-NetTCPConnection -LocalPort 18787 -State Listen -ErrorAction SilentlyContinue
if (-not $listeners) {
    Write-Output 'MCP is not running.'
    exit 0
}
foreach ($processId in ($listeners.OwningProcess | Select-Object -Unique)) {
    $processInfo = Get-CimInstance Win32_Process -Filter "ProcessId=$processId"
    if ($processInfo.CommandLine -notlike '*tools\primate-analytics-mcp\server.py*') {
        throw "Port 18787 belongs to another process; stop it manually."
    }
    Stop-Process -Id $processId -Force
}
Write-Output 'MCP stopped.'
