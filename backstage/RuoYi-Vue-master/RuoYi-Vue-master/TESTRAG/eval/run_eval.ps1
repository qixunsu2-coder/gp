param(
    [int]$TopK = 5,
    [double]$MinScore = 0.6,
    [string]$Base = 'http://localhost:8080/admin/kb/search',
    [switch]$Detail
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }
$evalPath = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\eval\retrieval_eval.jsonl'

function Norm([string]$s) {
    if ($null -eq $s) { return '' }
    return ($s -replace '[\$※\s]', '')
}

function Test-Section([string]$headingPath, [string]$section) {
    if ([string]::IsNullOrWhiteSpace($headingPath)) { return $false }
    $esc = [regex]::Escape($section)
    foreach ($seg in ($headingPath -split ' > ')) {
        if ($seg -match "^$esc\s") { return $true }
        if ($seg.Trim() -eq $section) { return $true }
    }
    return $false
}

function Test-Strict($hit, $q) {
    if ($hit.fileName -ne $q.file) { return $false }
    return (Test-Section $hit.headingPath $q.section)
}

function Test-Loose($hit, $q) {
    if (Test-Strict $hit $q) { return $true }
    foreach ($a in $q.accept) {
        if ($hit.fileName -ne $a.file) { continue }
        $hp = Norm $hit.headingPath
        $ap = Norm $a.headingPath
        if ($hp.EndsWith($ap)) { return $true }
    }
    return $false
}

$queries = Get-Content $evalPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }

$wc = New-Object System.Net.WebClient
$wc.Encoding = [System.Text.Encoding]::UTF8

$res = New-Object System.Collections.Generic.List[object]
$i = 0
foreach ($q in $queries) {
    $i++
    $url = "$Base`?query=$([uri]::EscapeDataString($q.query))&userId=1&subjectId=$($q.subjectId)&topK=$TopK&minScore=$MinScore"
    $resp = $wc.DownloadString($url) | ConvertFrom-Json
    $hits = @()
    if ($resp.data -and $resp.data.hits) { $hits = @($resp.data.hits) }

    $rS = 0; $rL = 0; $traceS = ''; $traceL = ''
    for ($k = 0; $k -lt $hits.Count; $k++) {
        $hit = $hits[$k]
        if ($rS -eq 0 -and (Test-Strict $hit $q)) { $rS = $k + 1; $traceS = "$($hit.fileName) > $($hit.headingPath)" }
        if ($rL -eq 0 -and (Test-Loose $hit $q)) { $rL = $k + 1; $traceL = "$($hit.fileName) > $($hit.headingPath)" }
    }
    $res.Add([pscustomobject]@{
            id = $q.id; subjectId = $q.subjectId; query = $q.query; expect = "$($q.file)#$($q.section)"
            nAccept = @($q.accept | Where-Object { $null -ne $_ }).Count; nHits = $hits.Count
            rankStrict = $rS; rankLoose = $rL; hitStrict = $traceS; hitLoose = $traceL
        })
}

function Stat($rows, $field) {
    $n = $rows.Count
    $r1 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 1 }).Count / $n
    $r3 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 3 }).Count / $n
    $r5 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 5 }).Count / $n
    $mrr = 0.0
    foreach ($x in $rows) { if ($x.$field -gt 0) { $mrr += 1.0 / $x.$field } }
    $mrr = $mrr / $n
    [pscustomobject]@{ Recall1 = [math]::Round($r1, 4); Recall3 = [math]::Round($r3, 4); Recall5 = [math]::Round($r5, 4); MRR = [math]::Round($mrr, 4) }
}

$sStrict = Stat $res 'rankStrict'
$sLoose = Stat $res 'rankLoose'

"===== TopK=$TopK  MinScore=$MinScore  N=$($res.Count) ====="
"严格口径(仅教材正文)   R@1={0}  R@3={1}  R@5={2}  MRR={3}" -f $sStrict.Recall1, $sStrict.Recall3, $sStrict.Recall5, $sStrict.MRR
"宽松口径(含等价来源)   R@1={0}  R@3={1}  R@5={2}  MRR={3}" -f $sLoose.Recall1, $sLoose.Recall3, $sLoose.Recall5, $sLoose.MRR
""
"--- 分科（宽松口径）---"
foreach ($sid in 1, 2, 3, 4) {
    $rows = @($res | Where-Object { $_.subjectId -eq $sid })
    if ($rows.Count -eq 0) { continue }
    $s1 = Stat $rows 'rankStrict'
    $s2 = Stat $rows 'rankLoose'
    "S$sid  strict R@1={0} R@3={1} R@5={2} MRR={3} | loose R@1={4} R@3={5} R@5={6} MRR={7}" -f $s1.Recall1, $s1.Recall3, $s1.Recall5, $s1.MRR, $s2.Recall1, $s2.Recall3, $s2.Recall5, $s2.MRR
}
""
"--- 未命中（宽松口径 rank=0）---"
$miss = @($res | Where-Object { $_.rankLoose -eq 0 })
if ($miss.Count -eq 0) { "(无)" } else {
    foreach ($m in $miss) { "$($m.id)  $($m.query)  expect=$($m.expect)  accept=$($m.nAccept)  hits=$($m.nHits)" }
}
""
"--- 严格未命中但宽松命中（等价来源救回）---"
$rescued = @($res | Where-Object { $_.rankStrict -eq 0 -and $_.rankLoose -gt 0 })
"共 $($rescued.Count) 条"
foreach ($r in $rescued) { "$($r.id)  strict=miss  loose=rank$($r.rankLoose)  $($r.query)"; "        -> $($r.hitLoose)" }
""
"--- 宽松 rank=1 但严格 rank>1（由等价来源提前）---"
$early = @($res | Where-Object { $_.rankLoose -eq 1 -and $_.rankStrict -gt 1 })
"共 $($early.Count) 条"
foreach ($r in $early) { "$($r.id)  strict=rank$($r.rankStrict) loose=rank1  $($r.query)"; "        -> $($r.hitLoose)" }
if ($Detail) {
    ""
    "--- 全部明细 ---"
    $res | Format-Table id, rankStrict, rankLoose, nAccept, nHits -AutoSize | Out-String -Width 200
}

$outPath = Join-Path $PSScriptRoot '_eval_result.jsonl'
$lines = foreach ($r in $res) { $r | ConvertTo-Json -Compress -Depth 3 }
[System.IO.File]::WriteAllLines($outPath, $lines, (New-Object System.Text.UTF8Encoding($false)))
""
"结果已写入: $outPath"