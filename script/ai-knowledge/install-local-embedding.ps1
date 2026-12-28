param(
    [string]$RuntimeRoot = 'E:\ERP-Forecast-Runtime\ai-embedding',
    [string]$Python = 'python',
    [string]$Npm = 'D:\nodejs\npm.cmd'
)

$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Path $RuntimeRoot -Force | Out-Null
$RuntimeRoot = (Resolve-Path -LiteralPath $RuntimeRoot).Path
$venv = Join-Path $RuntimeRoot 'venv'
$venvPython = Join-Path $venv 'Scripts\python.exe'
if (-not (Test-Path -LiteralPath $venvPython -PathType Leaf)) {
    & $Python -m venv $venv
    if ($LASTEXITCODE) { throw '无法创建向量服务的 Python 环境。' }
}
& $venvPython -m pip install --cache-dir (Join-Path $RuntimeRoot 'pip-cache') -r (Join-Path $PSScriptRoot 'requirements-local-embedding.txt')
if ($LASTEXITCODE) { throw '无法安装文本分词依赖。' }

$manifest = Join-Path $RuntimeRoot 'node_modules\onnxruntime-web\package.json'
if (!(Test-Path -LiteralPath $manifest) -or
    (Get-Content -LiteralPath $manifest -Raw | ConvertFrom-Json).version -ne '1.22.0') {
    & $Npm install --prefix $RuntimeRoot --cache (Join-Path $RuntimeRoot 'npm-cache') --no-audit --no-fund 'onnxruntime-web@1.22.0'
    if ($LASTEXITCODE) { throw '无法安装 ONNX WebAssembly 运行库。' }
}

$modelDirectory = Join-Path $RuntimeRoot 'bge-small-zh-v1.5'
New-Item -ItemType Directory -Path $modelDirectory -Force | Out-Null
$source = 'https://huggingface.co/Qdrant/bge-small-zh-v1.5/resolve/46fbe35fd4374a00fee7de77dfddaeb6dd6a2c59'
$hashes = @{
    'model_optimized.onnx' = '1294EA4B6331115A353D81F96B85E8C8D7FDCC284453D5B2FAB5B016230AAD38'
    'tokenizer.json' = '48CEA5D44424912A6FD1EA647BF4FE50B55AB8B1E5879C3275F80E339E8FAE26'
}
foreach ($name in $hashes.Keys) {
    $file = Join-Path $modelDirectory $name
    if ((Test-Path -LiteralPath $file -PathType Leaf) -and
        (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -eq $hashes[$name]) { continue }
    $download = "$file.download-$PID"
    try {
        & curl.exe --fail --location --silent --show-error --retry 2 --max-time 300 --output $download "$source/$name"
        if ($LASTEXITCODE -or (Get-FileHash -LiteralPath $download -Algorithm SHA256).Hash -ne $hashes[$name]) {
            throw "无法下载或校验 $name。"
        }
        Move-Item -LiteralPath $download -Destination $file -Force
    } finally {
        if (Test-Path -LiteralPath $download) { Remove-Item -LiteralPath $download }
    }
}
Write-Output "向量服务运行环境已就绪，路径为 $RuntimeRoot"
