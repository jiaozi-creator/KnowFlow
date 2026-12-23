$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$EnvFile = Join-Path $ProjectRoot '.env'

Write-Host '== KnowFlow 3.0.0 / Windows Docker startup ==' -ForegroundColor Cyan
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw '未找到 docker 命令。请先安装并启动 Docker Desktop。'
}

docker info *> $null
if ($LASTEXITCODE -ne 0) {
    throw 'Docker Engine 尚未启动。请启动 Docker Desktop 后重试。'
}

if (-not (Test-Path $EnvFile)) {
    Copy-Item (Join-Path $ProjectRoot '.env.example') $EnvFile
    Write-Host '已创建 .env。请先填写 JWT_SECRET；需要真实模型时再填写 AI_API_KEY。' -ForegroundColor Yellow
    notepad $EnvFile
    throw '完成 .env 配置后，重新运行 scripts\windows-start.ps1。'
}

$JwtLine = Get-Content $EnvFile | Where-Object { $_ -match '^\s*JWT_SECRET\s*=' } | Select-Object -First 1
$JwtSecret = if ($JwtLine) { ($JwtLine -split '=', 2)[1].Trim().Trim('"').Trim("'") } else { '' }
if ($JwtSecret.Length -lt 32 -or $JwtSecret -like 'replace-with-*') {
    throw '.env 中的 JWT_SECRET 必须替换为至少 32 个字符的随机密钥。'
}

Push-Location $ProjectRoot
try {
    docker compose --env-file $EnvFile config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'docker compose config 校验失败，请检查 .env 和 docker-compose.yml。' }

    docker compose --env-file $EnvFile up --build -d
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose 启动失败。运行 docker compose logs --tail=200 backend-api 查看日志。' }

    docker compose --env-file $EnvFile ps
    Write-Host ''
    Write-Host '前端: http://localhost:3000' -ForegroundColor Green
    Write-Host '后端健康检查: http://localhost:8080/actuator/health' -ForegroundColor Green
    Write-Host 'Swagger: http://localhost:8080/swagger-ui.html' -ForegroundColor Green
    Write-Host '注意：首次启动会执行 Flyway V14 数据库迁移。不会删除已有 Docker volumes。' -ForegroundColor Yellow
} finally {
    Pop-Location
}
