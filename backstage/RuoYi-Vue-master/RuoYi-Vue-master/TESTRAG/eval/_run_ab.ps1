param(
    [int]$ShortIntroLength = 100,
    [switch]$SkipA,
    [switch]$SkipB
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$evalDir  = $PSScriptRoot
$appUrl   = 'http://127.0.0.1:8080'
$qdrant   = 'http://127.0.0.1:6333'
$bgeUrl   = 'http://127.0.0.1:31416/health'
$javaExe  = 'C:\Users\su\.jdks\.jdk-17\bin\java.exe'
$jarDir   = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\ruoyi-admin\target'
$outLog   = Join-Path $evalDir '_app.out.log'
$errLog   = Join-Path $evalDir '_app.err.log'
$tokenFile = Join-Path $env:TEMP 'ry_token.txt'

if (-not (Test-Path $javaExe)) { $javaExe = (Get-Command java).Source }

function Wait-AppReady {
    for ($i = 0; $i -lt 90; $i++) {
        try {
            $s = (Invoke-WebRequest -Uri "$appUrl/" -TimeoutSec 5 -UseBasicParsing).StatusCode
            if ($s -eq 200) { return $true }
        } catch { }
        Start-Sleep -Seconds 2
    }
    return $false
}

function Stop-App {
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object {
        $_.CommandLine -and $_.CommandLine -like '*ruoyi-admin.jar*'
    } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Seconds 3
}

function Start-App([string[]]$extraArgs) {
    $spArgs = @('-jar', 'ruoyi-admin.jar') + $extraArgs
    Start-Process -FilePath $javaExe -ArgumentList $spArgs -WorkingDirectory $jarDir `
        -RedirectStandardOutput $outLog -RedirectStandardError $errLog | Out-Null
    if (-not (Wait-AppReady)) { throw '后端启动超时，请检查 _app.out.log' }
}

function Redis-Get([string]$key) {
    $client = New-Object System.Net.Sockets.TcpClient('127.0.0.1', 6379)
    $stream = $client.GetStream()
    $req = "*2`r`n`$3`r`nGET`r`n`$$($key.Length)`r`n$key`r`n"
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($req)
    $stream.Write($bytes, 0, $bytes.Length); $stream.Flush()
    Start-Sleep -Milliseconds 250
    $buf = New-Object byte[] 4096
    $n = $stream.Read($buf, 0, 4096)
    $resp = [System.Text.Encoding]::UTF8.GetString($buf, 0, $n)
    $client.Close()
    $lines = $resp -split "`r`n"
    if ($lines.Count -lt 2) { return $null }
    return $lines[1].Trim('"')
}

function Get-Token {
    $cap = Invoke-RestMethod -Uri "$appUrl/captchaImage" -TimeoutSec 20
    $code = Redis-Get ("captcha_codes:" + $cap.uuid)
    if (-not $code) { throw '读取验证码失败，确认 Redis 在 6379 且无密码' }
    $body = @{ username = 'admin'; password = 'admin123'; code = $code; uuid = $cap.uuid } | ConvertTo-Json -Compress
    $login = Invoke-RestMethod -Uri "$appUrl/login" -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 25
    if (-not $login.token) { throw "登录失败：$($login.msg)" }
    [IO.File]::WriteAllText($tokenFile, $login.token)
    return $login.token
}

function Auth-Headers {
    if (-not (Test-Path $tokenFile)) { return @{ Authorization = "Bearer $(Get-Token)" } }
    return @{ Authorization = "Bearer $([IO.File]::ReadAllText($tokenFile))" }
}

function Invoke-KbPost([string]$path) {
    for ($try = 0; $try -lt 2; $try++) {
        try {
            return Invoke-RestMethod -Uri "$appUrl$path" -Method Post -Headers (Auth-Headers) -TimeoutSec 30
        } catch {
            if ($try -eq 0) { Get-Token | Out-Null } else { throw }
        }
    }
}

function Invoke-KbGet([string]$path) {
    for ($try = 0; $try -lt 2; $try++) {
        try {
            return Invoke-RestMethod -Uri "$appUrl$path" -Headers (Auth-Headers) -TimeoutSec 30
        } catch {
            if ($try -eq 0) { Get-Token | Out-Null } else { throw }
        }
    }
}

function Get-Points {
    try { return (Invoke-RestMethod -Uri "$qdrant/collections/geekyan_knowledge" -TimeoutSec 10).result.points_count }
    catch { return -1 }
}

function Invoke-Revectorize([string]$label) {
    $t = Get-Token
    $r = Invoke-KbPost '/admin/kb/revectorize-all'
    if ($r.code -ne 200) { throw "[$label] 触发失败：$($r.msg)" }
    $taskId = $r.data.taskId
    Write-Host "[$label] 任务已启动 taskId=$taskId" -ForegroundColor Cyan
    $deadline = (Get-Date).AddMinutes(70)
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 30
        $p = (Invoke-KbGet '/admin/kb/revectorize-progress').data
        $line = "[{0}] {1}/{2} failed={3} chunks={4}" -f $label, $p.done, $p.total, $p.failed, $p.chunkCount
        Write-Host $line
        if (-not $p.running) {
            Write-Host "[$label] 完成：done=$($p.done) failed=$($p.failed) chunkCount=$($p.chunkCount) qdrant=$(Get-Points)" -ForegroundColor Green
            return [pscustomobject]@{ total = $p.total; done = $p.done; failed = $p.failed; chunkCount = $p.chunkCount; qdrant = (Get-Points) }
        }
    }
    throw "[$label] 轮询超时"
}

function Invoke-Eval([string]$tag) {
    $report = & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $evalDir 'run_eval.ps1') -Detail 2>&1
    $report | Out-File -Encoding utf8 (Join-Path $evalDir "_report_$tag.txt")
    Copy-Item (Join-Path $evalDir '_eval_result.jsonl') (Join-Path $evalDir "_eval_$tag.jsonl") -Force
    $lines = @(Get-Content (Join-Path $evalDir "_eval_$tag.jsonl"))
    Write-Host "[$tag] 评测完成，$($lines.Count) 条 → _eval_$tag.jsonl" -ForegroundColor Green
    return ($report | Select-Object -First 3) -join "`n"
}

function Stat-Rows($rows, [string]$field) {
    $n = @($rows).Count
    if ($n -eq 0) { return [pscustomobject]@{ R1 = 0; R3 = 0; R5 = 0; MRR = 0; N = 0 } }
    $r1 = @($rows | Where-Object { $_.$field -eq 1 }).Count / $n
    $r3 = @($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 3 }).Count / $n
    $r5 = @($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 5 }).Count / $n
    $mrr = 0.0
    foreach ($x in $rows) { if ($x.$field -gt 0) { $mrr += 1.0 / $x.$field } }
    $mrr = $mrr / $n
    [pscustomobject]@{ R1 = [math]::Round($r1, 4); R3 = [math]::Round($r3, 4); R5 = [math]::Round($r5, 4); MRR = [math]::Round($mrr, 4); N = $n }
}

function Show-Compare {
    $tags = @(
        @{ tag = 'baseline_1379'; name = '基线(1379片)' },
        @{ tag = 'intro_100';     name = 'A组(仅导语)' },
        @{ tag = 'both';          name = 'B组(双开)' }
    )
    $loaded = @{}
    foreach ($t in $tags) {
        $f = Join-Path $evalDir ("_eval_{0}.jsonl" -f $t.tag)
        if (-not (Test-Path $f) -and $t.tag -eq 'intro_100') {
            $legacy = Join-Path $evalDir '_eval_intro_only.jsonl'
            if (Test-Path $legacy) { $f = $legacy; Write-Host '提示：复用既有 _eval_intro_only.jsonl 作为A组结果' -ForegroundColor DarkYellow }
        }
        if (Test-Path $f) {
            $loaded[$t.tag] = @(Get-Content $f -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json })
        }
    }
    Write-Host ""
    Write-Host '================ 三组对照（严格口径）================' -ForegroundColor Yellow
    $hdr = "{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f '组别', 'R@1', 'R@3', 'R@5', 'MRR', 'N'
    Write-Host $hdr
    foreach ($t in $tags) {
        if (-not $loaded.ContainsKey($t.tag)) { continue }
        $s = Stat-Rows $loaded[$t.tag] 'rankStrict'
        Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f $t.name, $s.R1, $s.R3, $s.R5, $s.MRR, $s.N)
    }
    Write-Host ""
    Write-Host '================ 三组对照（宽松口径）================' -ForegroundColor Yellow
    Write-Host $hdr
    foreach ($t in $tags) {
        if (-not $loaded.ContainsKey($t.tag)) { continue }
        $s = Stat-Rows $loaded[$t.tag] 'rankLoose'
        Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f $t.name, $s.R1, $s.R3, $s.R5, $s.MRR, $s.N)
    }
    Write-Host ""
    Write-Host '================ 分科宽松 R@1 ================' -ForegroundColor Yellow
    Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8}" -f '组别', 'S1(DS)', 'S2(CO)', 'S3(OS)', 'S4(CN)')
    foreach ($t in $tags) {
        if (-not $loaded.ContainsKey($t.tag)) { continue }
        $vals = @()
        foreach ($sid in 1, 2, 3, 4) {
            $rows = @($loaded[$t.tag] | Where-Object { $_.subjectId -eq $sid })
            $vals += (Stat-Rows $rows 'rankLoose').R1
        }
        Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8}" -f $t.name, $vals[0], $vals[1], $vals[2], $vals[3])
    }
    Write-Host ""
    Write-Host '================ 逐条差异（基线 → B组）================' -ForegroundColor Yellow
    if ($loaded.ContainsKey('baseline_1379') -and $loaded.ContainsKey('both')) {
        $b = @{}
        foreach ($r in $loaded['baseline_1379']) { $b[$r.id] = $r }
        foreach ($r in $loaded['both']) {
            $o = $b[$r.id]
            if ($null -eq $o) { continue }
            if ($o.rankStrict -ne $r.rankStrict -or $o.rankLoose -ne $r.rankLoose) {
                Write-Host ("{0,-8} strict {1}->{2}   loose {3}->{4}   {5}" -f $r.id, $o.rankStrict, $r.rankStrict, $o.rankLoose, $r.rankLoose, $r.query)
            }
        }
    }
}

try {
    $h = Invoke-RestMethod -Uri $bgeUrl -TimeoutSec 10
    if ($h.status -ne 'ok') { throw 'BGE-M3 未就绪' }
} catch {
    throw 'BGE-M3 (31416) 未就绪，先启动嵌入服务'
}

if (-not $SkipA) {
    Write-Host '===== A组：仅导语过滤（threshold=' $ShortIntroLength '）=====' -ForegroundColor Magenta
    Stop-App
    Start-App @("--geekyan.chunk.filter.short-intro-length=$ShortIntroLength", '--geekyan.chunk.filter.exam-heading-enabled=false')
    Write-Host '后端已以A组参数启动' -ForegroundColor Green
    Invoke-Revectorize 'A组' | Out-Null
    Invoke-Eval 'intro_100' | Out-Null
}

if (-not $SkipB) {
    Write-Host '===== B组：导语 + 习题 双开 =====' -ForegroundColor Magenta
    Stop-App
    Start-App @("--geekyan.chunk.filter.short-intro-length=$ShortIntroLength", '--geekyan.chunk.filter.exam-heading-enabled=true')
    Write-Host '后端已以B组参数启动' -ForegroundColor Green
    Invoke-Revectorize 'B组' | Out-Null
    Invoke-Eval 'both' | Out-Null
}

Write-Host '===== 恢复默认（全关），不影响已入库切片 =====' -ForegroundColor Magenta
Stop-App
Start-App @()
Write-Host '后端已恢复默认配置启动' -ForegroundColor Green

Show-Compare
Write-Host '全部完成。结果文件：_eval_intro_100.jsonl / _eval_both.jsonl / _report_intro_100.txt / _report_both.txt' -ForegroundColor Green