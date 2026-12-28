param(
    [string]$RuntimeRoot = 'E:\ERP-Forecast-Runtime\ai-embedding',
    [string]$Node = 'D:\nodejs\node.exe',
    [switch]$Background
)

$ErrorActionPreference = 'Stop'
$entry = Join-Path $PSScriptRoot 'local-embeddings.cjs'
if ($Background) {
    Start-Process -FilePath $Node -ArgumentList ('"{0}" "{1}"' -f $entry, $RuntimeRoot) -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $RuntimeRoot 'service.out.log') `
        -RedirectStandardError (Join-Path $RuntimeRoot 'service.err.log')
    return
}
& $Node $entry $RuntimeRoot
exit $LASTEXITCODE
