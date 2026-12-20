# 一键更新云服务器（同窗书）
# 用法：先手动启动 ECS 实例，然后在仓库根运行
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1 -Fresh   # 删库重建
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1 -Server 1.2.3.4
# 输出只有一行 true 或 false；false 时附一行错误说明（直接发给 AI 即可）。
# 注意：节省停机模式下公网 IP 可能变化，脚本会依次尝试下面几个地址，都连不上时用 -Server 手工指定。
param(
    [string[]]$Server = @('114.55.1.139', '8.149.233.30'),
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

# 2. 等 22 端口（多个候选地址依次尝试，取第一个通的）
$portOpen = $false
foreach ($candidate in $Server) {
    $deadline = (Get-Date).AddSeconds($WaitSeconds)
    while ((Get-Date) -lt $deadline) {
        $c = New-Object System.Net.Sockets.TcpClient
        try {
            $null = $c.ConnectAsync($candidate, 22).Wait(3000)
            if ($c.Connected) { $portOpen = $true }
        } catch { }
        finally { $c.Close() }
        if ($portOpen) { break }
        Start-Sleep -Seconds 5
    }
    if ($portOpen) { $Server = $candidate; break }
}
if (-not $portOpen) { Fail "服务器 22 端口连不上（试过 $($Server -join ', ')）：请确认实例已「运行中」；若公网 IP 变了，用 -Server 新IP 重跑" }

$sshOpts = @('-i', $KeyFile, '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=no', '-o', 'ConnectTimeout=15')

# 3. 上传 bundle 和脚本
& scp @sshOpts $bundleLocal "${User}@${Server}:/opt/update.bundle" 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Fail "bundle 上传失败（scp 返回 $LASTEXITCODE）" }

$scriptLocal = Join-Path $repo 'deploy\update-server.sh'
& scp @sshOpts $scriptLocal "${User}@${Server}:/opt/update-server.sh" 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Fail "更新脚本上传失败（scp 返回 $LASTEXITCODE）" }

# 顺手把 HTTPS 相关脚本也传上去，之后可直接 ssh 执行（不影响本次部署）
foreach ($extra in @('deploy\enable-https.sh', 'deploy\renew-cert.sh')) {
    $p = Join-Path $repo $extra
    if (Test-Path $p) {
        & scp @sshOpts $p "${User}@${Server}:/opt/$(Split-Path $p -Leaf)" 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { Fail "$extra 上传失败（scp 返回 $LASTEXITCODE）" }
    }
}

# 3.5 有本地凭证文件就一起传（放到 /opt/server.env，由远端脚本落到仓库 .env）
$envLocal = Join-Path $repo 'deploy\server.env'
if (Test-Path $envLocal) {
    & scp @sshOpts $envLocal "${User}@${Server}:/opt/server.env" 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { Fail "server.env 上传失败（scp 返回 $LASTEXITCODE）" }
}

# 3.6 支付宝钥匙（gitignored，不上仓库）：传到服务器 /opt/alipay，由 docker-compose 只读挂进容器
$alipayDir = Join-Path $repo 'deploy\alipay'
if (Test-Path (Join-Path $alipayDir 'app_private_key.pem')) {
    & ssh @sshOpts "${User}@${Server}" 'mkdir -p /opt/alipay' 2>&1 | Out-Null
    foreach ($f in @('app_private_key.pem', 'alipay_public_key.pem')) {
        $src = Join-Path $alipayDir $f
        if (Test-Path $src) {
            & scp @sshOpts $src "${User}@${Server}:/opt/alipay/$f" 2>&1 | Out-Null
            if ($LASTEXITCODE -ne 0) { Fail "支付宝密钥 $f 上传失败（scp 返回 $LASTEXITCODE）" }
        }
    }
}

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
    # 部署成功后自动跑线上只读抽查（tools/verify-online.mjs：只读，不写业务数据）
    $verifyScript = Join-Path $repo 'tools\verify-online.mjs'
    if (Test-Path $verifyScript) {
        & node $verifyScript 2>&1 | ForEach-Object { Write-Output "$_" }
        if ($LASTEXITCODE -ne 0) { Fail 'E_VERIFY 部署成功但线上抽查失败（见上方 FAIL 行）' }
    }
    exit 0
}

$code = 'E_UNKNOWN'
$msg = "$resultLine"
if ("$resultLine" -match 'CODE=([A-Z_]+)') { $code = $Matches[1] }
if ("$resultLine" -match 'MSG=(.*)$') { $msg = $Matches[1] }
Fail "$code $msg"
