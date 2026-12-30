param(
    [int]$MaxMinutes = 70,
    [int]$PollSeconds = 30
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$evalDir = $PSScriptRoot
$appUrl = 'http://127.0.0.1:8080'
$qdrant = 'http://127.0.0.1:6333'
$tokenFile = Join-Path $env:TEMP 'ry_token.txt'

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
    if (-not $code) { throw '读取验证码失败' }
    $body = @{ username = 'admin'; password = 'admin123'; code = $code; uuid = $cap.uuid } | ConvertTo-Json -Compress
    $login = Invoke-RestMethod -Uri "$appUrl/login" -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 25
    if (-not $login.token) { throw "登录失败：$($login.msg)" }
    [IO.File]::WriteAllText($tokenFile, $login.token)
    return $login.token
}

function Get-Token2 {
    for ($i = 0; $i -lt 3; $i++) {
        try { return (Get-Token) } catch { Start-Sleep -Seconds 3 }
    }
    throw '连续三次登录取 token 失败'
}

function Get-Points {
    try { return (Invoke-RestMethod -Uri "$qdrant/collections/geekyan_knowledge" -TimeoutSec 10).result.points_count }
    catch { return -1 }
}

function Get-Progress {
    $token = if (Test-Path $tokenFile) { [IO.File]::ReadAllText($tokenFile) } else { Get-Token2 }
    try {
        return (Invoke-RestMethod -Uri "$appUrl/admin/kb/revectorize-progress" -Headers @{ Authorization = "Bearer $token" } -TimeoutSec 20)
    } catch {
        $code = $null
        if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode }
        if ($code -eq 401) {
            Get-Token2 | Out-Null
            return (Invoke-RestMethod -Uri "$appUrl/admin/kb/revectorize-progress" -Headers @{ Authorization = "Bearer $([IO.File]::ReadAllText($tokenFile))" } -TimeoutSec 20)
        }
        return $null
    }
}

Write-Host '===== B组：导语 + 习题 双开 ====='
$token = Get-Token2
$r = Invoke-RestMethod -Uri "$appUrl/admin/kb/revectorize-all" -Method Post -Headers @{ Authorization = "Bearer $token" } -TimeoutSec 40
if ($r.code -ne 200) { throw "触发失败：$($r.msg)" }
$taskId = $r.data.taskId
Write-Host "任务已启动 taskId=$taskId  qdrant初始=$(Get-Points)"

$deadline = (Get-Date).AddMinutes($MaxMinutes)
$lastDone = -1
$stallCount = 0
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds $PollSeconds
    $resp = Get-Progress
    if ($null -eq $resp) {
        $stallCount++
        Write-Host "[B组] 查询失败（第 $stallCount 次），继续重试；qdrant=$(Get-Points)"
        if ($stallCount -ge 20) { throw '连续 20 次无法连接后端，判定后端已退出' }
        continue
    }
    $stallCount = 0
    $p = $resp.data
    Write-Host ("[B组] {0}/{1} failed={2} chunks={3} qdrant={4}" -f $p.done, $p.total, $p.failed, $p.chunkCount, (Get-Points))
    if ($p.done -eq $lastDone) {
        $stallCount++
        if ($stallCount -ge 30) { throw "进度停在 $lastDone 超过 $($30 * $PollSeconds / 60) 分钟" }
    } else {
        $stallCount = 0
        $lastDone = $p.done
    }
    if (-not $p.running) {
        Write-Host ("[B组] 完成 done={0} failed={1} chunkCount={2} qdrant={3}" -f $p.done, $p.failed, $p.chunkCount, (Get-Points)) -ForegroundColor Green
        break
    }
}

Write-Host '===== B组评测 ====='
$report = & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $evalDir 'run_eval.ps1') -Detail 2>&1
$report | Out-File -Encoding utf8 (Join-Path $evalDir '_report_both.txt')
Copy-Item (Join-Path $evalDir '_eval_result.jsonl') (Join-Path $evalDir '_eval_both.jsonl') -Force
Write-Host "评测完成 → _eval_both.jsonl ($((Get-Content (Join-Path $evalDir '_eval_both.jsonl')).Count) 条)"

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

$tags = @(
    @{ tag = 'baseline_1379'; name = '基线(1379)' },
    @{ tag = 'intro_100';     name = 'A组(仅导语)' },
    @{ tag = 'both';          name = 'B组(双开)' }
)
$loaded = @{}
foreach ($t in $tags) {
    $f = Join-Path $evalDir ("_eval_{0}.jsonl" -f $t.tag)
    if (Test-Path $f) {
        $loaded[$t.tag] = @(Get-Content $f -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json })
    }
}

Write-Host ''
Write-Host '================ 三组对照（严格口径）================' -ForegroundColor Yellow
Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f '组别', 'R@1', 'R@3', 'R@5', 'MRR', 'N')
foreach ($t in $tags) {
    if (-not $loaded.ContainsKey($t.tag)) { continue }
    $s = Stat-Rows $loaded[$t.tag] 'rankStrict'
    Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f $t.name, $s.R1, $s.R3, $s.R5, $s.MRR, $s.N)
}
Write-Host ''
Write-Host '================ 三组对照（宽松口径）================' -ForegroundColor Yellow
Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f '组别', 'R@1', 'R@3', 'R@5', 'MRR', 'N')
foreach ($t in $tags) {
    if (-not $loaded.ContainsKey($t.tag)) { continue }
    $s = Stat-Rows $loaded[$t.tag] 'rankLoose'
    Write-Host ("{0,-14} {1,8} {2,8} {3,8} {4,8} {5,6}" -f $t.name, $s.R1, $s.R3, $s.R5, $s.MRR, $s.N)
}
Write-Host ''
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
Write-Host ''
Write-Host '================ 逐条差异（基线 → B组）================' -ForegroundColor Yellow
if ($loaded.ContainsKey('baseline_1379') -and $loaded.ContainsKey('both')) {
    $b = @{}
    foreach ($row in $loaded['baseline_1379']) { $b[$row.id] = $row }
    $diff = 0
    foreach ($row in $loaded['both']) {
        $o = $b[$row.id]
        if ($null -eq $o) { continue }
        if ($o.rankStrict -ne $row.rankStrict -or $o.rankLoose -ne $row.rankLoose) {
            $diff++
            Write-Host ("{0,-8} strict {1}->{2}   loose {3}->{4}   {5}" -f $row.id, $o.rankStrict, $row.rankStrict, $o.rankLoose, $row.rankLoose, $row.query)
        }
    }
    Write-Host "差异条数=$diff"
}
Write-Host 'B组完成' -ForegroundColor Green