param(
    [string]$ChatUrl = 'http://localhost:8080/admin/kb/chat',
    [string]$SearchUrl = 'http://localhost:8080/admin/kb/search',
    [string]$EvalPath = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\eval\retrieval_eval.jsonl',
    [int]$TopK = 5,
    [double]$MinScore = 0.6,
    [switch]$VerifyRefs
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$wc = New-Object System.Net.WebClient
$wc.Encoding = [System.Text.Encoding]::UTF8

$queries = Get-Content $EvalPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }

$rows = New-Object System.Collections.Generic.List[object]
$idx = 0
foreach ($q in $queries) {
    $idx++
    $form = New-Object System.Collections.Specialized.NameValueCollection
    $form['question'] = $q.query
    $form['userId'] = '1'
    $form['subjectId'] = "$($q.subjectId)"

    $attempt = 0
    $resp = $null
    $lastErr = ''
    $sw = $null
    while ($attempt -lt 3 -and $null -eq $resp) {
        $attempt++
        $sw = [System.Diagnostics.Stopwatch]::StartNew()
        try {
            $bytes = $wc.UploadValues($ChatUrl, 'POST', $form)
            $sw.Stop()
            $tmp = [System.Text.Encoding]::UTF8.GetString($bytes) | ConvertFrom-Json
            if ($tmp.code -ne 200) { throw "接口返回 code=$($tmp.code) msg=$($tmp.msg)" }
            $resp = $tmp
        } catch {
            $sw.Stop()
            $lastErr = $_.Exception.Message
            if ($attempt -ge 3) { break }
            Start-Sleep -Seconds 2
        }
    }

    try {
        if ($null -eq $resp) { throw $lastErr }
        $answer = [string]$resp.data.answer
        $refs = @($resp.data.references)

        $mismatch = 0
        if ($VerifyRefs) {
            $url = "$SearchUrl`?query=$([uri]::EscapeDataString($q.query))&userId=1&subjectId=$($q.subjectId)&topK=$TopK&minScore=$MinScore"
            $sresp = $wc.DownloadString($url) | ConvertFrom-Json
            $hits = @($sresp.data.hits)
            foreach ($r in $refs) {
                $found = @($hits | Where-Object { $_.fileName -eq $r.fileName -and $_.headingPath -eq $r.headingPath }).Count
                if ($found -lt 1) { $mismatch++ }
            }
        }

        $rows.Add([pscustomobject]@{
                id          = $q.id
                subjectId   = $q.subjectId
                query       = $q.query
                answer      = $answer
                refs        = $refs
                refCount    = $refs.Count
                latencyMs   = $sw.ElapsedMilliseconds
                attempts    = $attempt
                ok          = $true
                error       = ''
                refMismatch = $mismatch
            })
        $head = ($answer -replace '\s+', ' ')
        if ($head.Length -gt 40) { $head = $head.Substring(0, 40) }
        "[{0}/{1}] {2}  {3}ms  try={4}  refs={5}  mismatch={6}  {7}" -f $idx, $queries.Count, $q.id, $sw.ElapsedMilliseconds, $attempt, $refs.Count, $mismatch, $head | Write-Host
    } catch {
        $rows.Add([pscustomobject]@{
                id          = $q.id
                subjectId   = $q.subjectId
                query       = $q.query
                answer      = ''
                refs        = @()
                refCount    = 0
                latencyMs   = $sw.ElapsedMilliseconds
                attempts    = $attempt
                ok          = $false
                error       = $_.Exception.Message
                refMismatch = -1
            })
        "[{0}/{1}] {2}  FAILED  {3}" -f $idx, $queries.Count, $q.id, $_.Exception.Message | Write-Host
    }
}

$okRows = @($rows | Where-Object { $_.ok })
$failRows = @($rows | Where-Object { -not $_.ok })
$emptyRows = @($okRows | Where-Object { [string]::IsNullOrWhiteSpace($_.answer) })
$lat = @($okRows | ForEach-Object { $_.latencyMs })
$avgMs = if ($lat.Count -gt 0) { [math]::Round(($lat | Measure-Object -Average).Average, 1) } else { 0 }
$minMs = if ($lat.Count -gt 0) { ($lat | Measure-Object -Minimum).Minimum } else { 0 }
$maxMs = if ($lat.Count -gt 0) { ($lat | Measure-Object -Maximum).Maximum } else { 0 }
$avgRefs = if ($okRows.Count -gt 0) { [math]::Round(($okRows | Measure-Object -Property refCount -Average).Average, 2) } else { 0 }
$retried = @($rows | Where-Object { $_.attempts -gt 1 })
$totalMismatch = if ($VerifyRefs) { ($okRows | Measure-Object -Property refMismatch -Sum).Sum } else { 'n/a(未校验)' }

""
"===== 问答端到端评测汇总（N=$($rows.Count)）====="
"成功={0}  失败={1}  空答案={2}" -f $okRows.Count, $failRows.Count, $emptyRows.Count
"端到端耗时 avg={0}ms  min={1}ms  max={2}ms" -f $avgMs, $minMs, $maxMs
"平均引用条数={0}" -f $avgRefs
"经历重试的条数={0}" -f $retried.Count
"引用回填与检索不一致条数={0}" -f $totalMismatch
""
if ($failRows.Count -gt 0) {
    "--- 失败清单 ---"
    foreach ($r in $failRows) { "$($r.id)  $($r.query)  -> $($r.error)" }
    ""
}
if ($emptyRows.Count -gt 0) {
    "--- 空答案清单 ---"
    foreach ($r in $emptyRows) { "$($r.id)  $($r.query)" }
    ""
}
if ($VerifyRefs) {
    $bad = @($rows | Where-Object { $_.ok -and $_.refMismatch -gt 0 })
    "--- 引用回填不一致清单（应为 0）---"
    if ($bad.Count -eq 0) { "(无)" } else {
        foreach ($r in $bad) { "$($r.id)  不一致引用数=$($r.refMismatch)" }
    }
}

$outPath = Join-Path $PSScriptRoot '_chat_result.jsonl'
$lines = foreach ($r in $rows) { $r | ConvertTo-Json -Compress -Depth 6 }
[System.IO.File]::WriteAllLines($outPath, $lines, (New-Object System.Text.UTF8Encoding($false)))
""
"结果已写入: $outPath"