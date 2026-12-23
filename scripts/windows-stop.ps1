$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $ProjectRoot
try {
    docker compose down
    if ($LASTEXITCODE -ne 0) { throw '停止服务失败。' }
    Write-Host 'KnowFlow 已停止。PostgreSQL/MinIO volumes 已保留。' -ForegroundColor Green
} finally {
    Pop-Location
}
