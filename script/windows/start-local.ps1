param(
    [string]$JavaHome = 'D:\Java\jdk-11',
    [string]$ToolsDirectory = 'D:\tools',
    [int]$TenantId = 1,
    [int]$McpPort = 18787
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$logDirectory = Join-Path $repo 'ai-admin-server\target\local-logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null

function Test-LocalPort([int]$Port) {
    $socket = [System.Net.Sockets.TcpClient]::new()
    try { $socket.Connect('127.0.0.1', $Port); return $true }
    catch { return $false }
    finally { $socket.Dispose() }
}

function Start-LocalProcess([string]$Name, [string]$Executable, [string[]]$ProcessArguments, [string]$Directory, [int]$Port) {
    if (Test-LocalPort $Port) { Write-Output "$Name already listens on $Port"; return }
    if (-not (Test-Path -LiteralPath $Executable)) { throw "Missing executable: $Executable" }
    $process = Start-Process -FilePath $Executable -ArgumentList $ProcessArguments -WorkingDirectory $Directory -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logDirectory "$Name.out.log") -RedirectStandardError (Join-Path $logDirectory "$Name.err.log") -PassThru
    for ($attempt = 0; $attempt -lt 120; $attempt++) {
        if (Test-LocalPort $Port) { Write-Output "$Name listening on $Port (PID $($process.Id))"; return }
        if ($process.HasExited) { throw "$Name exited. See $logDirectory\$Name.err.log and $Name.out.log" }
        Start-Sleep -Milliseconds 500
    }
    throw "$Name startup timed out. See $logDirectory"
}

$mysqlRoot = Join-Path $ToolsDirectory 'mysql-8.0.40-winx64'
if (-not (Test-Path -LiteralPath (Join-Path $mysqlRoot 'data\mysql'))) {
    throw 'MySQL data directory is not initialized. Initialize and import the project database before starting.'
}
Start-LocalProcess 'mysql' (Join-Path $mysqlRoot 'bin\mysqld.exe') @("--basedir=$mysqlRoot", "--datadir=$mysqlRoot\data", '--bind-address=127.0.0.1', '--port=3306', '--mysqlx=OFF', '--console') $mysqlRoot 3306
$redis = Get-ChildItem -LiteralPath (Join-Path $ToolsDirectory 'redis-7.4.11') -Recurse -Filter 'redis-server.exe' | Select-Object -First 1
if (-not $redis) { throw 'Redis executable not found.' }
Start-LocalProcess 'redis' $redis.FullName @('--bind', '127.0.0.1', '--port', '6379', '--appendonly', 'yes') $redis.DirectoryName 6379
$env:PRIMATE_TENANT_ID = [string]$TenantId
$jar = Join-Path $repo 'ai-admin-server\target\yudao-server.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw "Build the backend first: $jar" }
Start-LocalProcess 'backend' (Join-Path $JavaHome 'bin\java.exe') @('-Xms256m', '-Xmx1024m', '-Dfile.encoding=UTF-8', '-jar', $jar, '--spring.profiles.active=local', "--yudao.ai1.mcp-process.port=$McpPort", "--yudao.ai1.mcp-process.tenant-id=$TenantId") $repo 48080
if (-not (Test-LocalPort $McpPort)) { throw "MCP is not listening on $McpPort. Check tools/primate-analytics-mcp/server-error.log" }
Write-Output "Backend: http://127.0.0.1:48080; MCP: http://127.0.0.1:$McpPort/mcp"

$healthChecks = [ordered]@{}
if ($env:ERP_FORECAST_ENABLED -ne 'false') {
    $healthChecks['ERP Forecast'] = if ($env:ERP_FORECAST_URL) { $env:ERP_FORECAST_URL } else { 'http://127.0.0.1:18765' }
}
if ($env:YUDAO_LOCAL_SERVICES_ENABLED -ne 'false' -and $env:YUDAO_LOCAL_SERVICES_EMBEDDING_ENABLED -ne 'false') {
    $healthChecks['AI Embeddings'] = 'http://127.0.0.1:18766'
}
foreach ($name in $healthChecks.Keys) {
    $url = $healthChecks[$name].TrimEnd('/') + '/health'
    try {
        $health = Invoke-RestMethod -Uri $url -TimeoutSec 5 -UseBasicParsing
        if ($health.status -ne 'ok') { throw 'Unexpected health status' }
    } catch {
        throw "$name did not pass its health check at $url. See $logDirectory."
    }
    Write-Output "${name}: $($healthChecks[$name])"
}
