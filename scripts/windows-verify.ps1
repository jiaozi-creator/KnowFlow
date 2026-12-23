$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

function Invoke-Checked([string]$Command, [string[]]$Arguments, [string]$WorkingDirectory) {
    Push-Location $WorkingDirectory
    try {
        & $Command @Arguments
        if ($LASTEXITCODE -ne 0) { throw "$Command $($Arguments -join ' ') 执行失败，退出码 $LASTEXITCODE。" }
    } finally {
        Pop-Location
    }
}

Write-Host '== Backend tests (Java 21 + Maven) ==' -ForegroundColor Cyan
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw '未找到 Java。请安装 JDK 21。' }
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { throw '未找到 Maven。请安装 Maven 3.9+ 并配置 PATH。' }
Invoke-Checked 'mvn' @('-version') (Join-Path $ProjectRoot 'backend')
Invoke-Checked 'mvn' @('test') (Join-Path $ProjectRoot 'backend')

Write-Host '== Frontend checks (Node 22) ==' -ForegroundColor Cyan
if (-not (Get-Command node -ErrorAction SilentlyContinue)) { throw '未找到 Node.js。请安装 Node.js 22。' }
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) { throw '未找到 npm。' }
Invoke-Checked 'npm' @('ci') (Join-Path $ProjectRoot 'frontend')
Invoke-Checked 'npm' @('run', 'build') (Join-Path $ProjectRoot 'frontend')
Invoke-Checked 'npm' @('run', 'lint') (Join-Path $ProjectRoot 'frontend')

Write-Host 'Backend tests and frontend build/lint completed successfully.' -ForegroundColor Green
