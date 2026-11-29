# 一键更新云服务器（8.149.233.30）
# 用法：先手动启动 ECS 实例，然后运行
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1 -Fresh   # 删库重建
# 输出只有一行 true 或 false；false 时附一行错误说明（直接发给 AI 即可）。
param(
    [string]$Server = '8.149.233.30',
    [string]$User = 'root',
    [string]$KeyFile = "$env:USERPROFILE\.ssh\id_ed25519",
    [switch]$Fresh,
    [int]$WaitSeconds = 300
)

$ErrorActionPreference = 'Continue'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repo = Split-Path -Parent $PSScriptRoot
$tmp = Join-Path $env:TEMP 'tl-deploy'
if (-not (Test-Path $tmp)) { New-Item -ItemType Directory -Path $tmp | Out-Null }
$bundleLocal = Join-Path $tmp 'update.bundle'

function Fail([string]$msg) {
    Write-Output 'false'
    Write-Output "错误: $msg"
    exit 1
}

if (-not (Test-Path $KeyFile)) { Fail "找不到 SSH 私钥 $KeyFile" }

# 1. 本地打 bundle
if (Test-Path $bundleLocal) { Remove-Item $bundleLocal -Force }
Push-Location $repo
& git bundle create $bundleLocal --all 2>&1 | Out-Null
$gitExit = $LASTEXITCODE
Pop-Location
if ($gitExit -ne 0 -or -not (Test-Path $bundleLocal)) { Fail "git bundle 生成失败（本地仓库不干净或 git 不可用）" }

# 2. 等 22 端口
$deadline = (Get-Date).AddSeconds($WaitSeconds)
$portOpen = $false
while ((Get-Date) -lt $deadline) {
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $null = $c.ConnectAsync($Server, 22).Wait(3000)
        if ($c.Connected) { $portOpen = $true }
    } catch { }
    finally { $c.Close() }
    if ($portOpen) { break }
    Start-Sleep -Seconds 5
}
if (-not $portOpen) { Fail "服务器 22 端口连不上：请确认实例已「运行中」，并检查安全组入方向 22/80/8080/8088 是否放行" }

$sshOpts = @('-i', $KeyFile, '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=no', '-o', 'ConnectTimeout=15')

# 3. 上传 bundle 和脚本
& scp @sshOpts $bundleLocal "${User}@${Server}:/opt/update.bundle" 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Fail "bundle 上传失败（scp 返回 $LASTEXITCODE）" }

$scriptLocal = Join-Path $repo 'deploy\update-server.sh'
& scp @sshOpts $scriptLocal "${User}@${Server}:/opt/update-server.sh" 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Fail "更新脚本上传失败（scp 返回 $LASTEXITCODE）" }

# 4. 远端执行
$remoteCmd = 'bash /opt/update-server.sh'
if ($Fresh) { $remoteCmd = 'bash /opt/update-server.sh --fresh' }
$out = & ssh @sshOpts "${User}@${Server}" $remoteCmd 2>&1
$exit = $LASTEXITCODE

$text = ($out | ForEach-Object { "$_" }) -join "`n"
$resultLine = ($out | Where-Object { "$_" -like 'RESULT=*' } | Select-Object -Last 1)

if (-not $resultLine) {
    $tailText = ($text -split "`n" | Where-Object { $_ -ne '' } | Select-Object -Last 1)
    Fail "远端没有返回结果（ssh 退出码 $exit）：$tailText"
}

if ("$resultLine" -like 'RESULT=true*') {
    Write-Output 'true'
    exit 0
}

$code = 'E_UNKNOWN'
$msg = "$resultLine"
if ("$resultLine" -match 'CODE=([A-Z_]+)') { $code = $Matches[1] }
if ("$resultLine" -match 'MSG=(.*)$') { $msg = $Matches[1] }
Fail "$code $msg"
