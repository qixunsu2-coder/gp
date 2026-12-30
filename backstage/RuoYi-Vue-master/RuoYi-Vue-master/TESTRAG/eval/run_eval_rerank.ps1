param(
    [int]$TopK = 5,
    [int]$Pool = 15,
    [double]$MinScore = 0.6,
    [string]$Base = 'http://localhost:8080/admin/kb/search',
    [double]$DocTypeBoost = 0.02,
    [double]$LexWeight = 0.30,
    [switch]$Detail
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }
$evalPath = Join-Path $PSScriptRoot 'retrieval_eval.jsonl'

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

$stopChars = '的了是在和与或及等对为把被这那其之以就都也很更最可需要应能会从到上下中内外前后个条种些么什怎样吗呢吧啊'

function Get-Terms([string]$text) {
    $set = New-Object System.Collections.Generic.HashSet[string]
    foreach ($m in [regex]::Matches($text, '[A-Za-z][A-Za-z0-9/+#\.\-]{1,}')) {
        [void]$set.Add($m.Value.ToLower())
    }
    $zh = ($text -replace '[^\u4e00-\u9fa5]', '')
    for ($i = 0; $i -lt $zh.Length - 1; $i++) {
        $bg = $zh.Substring($i, 2)
        $c0 = $bg.Substring(0, 1); $c1 = $bg.Substring(1, 1)
        if ($stopChars.IndexOf($c0) -ge 0 -or $stopChars.IndexOf($c1) -ge 0) { continue }
        [void]$set.Add($bg)
    }
    return $set
}

function Get-LexScore($hit, $qTerms) {
    if ($qTerms.Count -eq 0) { return 0.0 }
    $content = [string]$hit.content
    if ([string]::IsNullOrWhiteSpace($content)) { return 0.0 }
    $lower = $content.ToLower()
    $found = 0
    foreach ($t in $qTerms) { if ($lower.Contains($t)) { $found++ } }
    return [math]::Round($found / $qTerms.Count, 4)
}

$rewriteMap = @{
    '栈和队列的对比'                          = '栈和队列的区别 栈 后进先出 LIFO 队列 先进先出 FIFO 顺序栈 循环队列'
    '二叉排序树的查找过程'                      = '二叉排序树 查找过程 二叉查找树 BST 树表查找 平均查找长度'
    '平衡二叉树的旋转调整'                      = '平衡二叉树 AVL 旋转调整 LL RR LR RL 平衡因子'
    '各种排序算法的时间复杂度和稳定性对比'          = '排序算法 时间复杂度 稳定性对比 直接插入排序 冒泡排序 简单选择排序 希尔排序 快速排序 堆排序 归并排序 基数排序'
    'I/O控制方式有哪些'                        = 'I/O控制方式 程序查询方式 中断方式 DMA方式 通道方式 输入输出'
    'TCP拥塞控制'                            = 'TCP 慢开始 拥塞避免 快重传 快恢复'
    'TCP三次握手'                            = 'TCP 三次握手 三次连接 建立连接 同步位SYN 确认位ACK'
}

$queries = Get-Content $evalPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }

$wc = New-Object System.Net.WebClient
$wc.Encoding = [System.Text.Encoding]::UTF8

function Invoke-Search([string]$q, [int]$subjectId, [string]$query) {
    $url = "$Base`?query=$([uri]::EscapeDataString($query))&userId=1&subjectId=$subjectId&topK=$Pool&minScore=$MinScore"
    $resp = $wc.DownloadString($url) | ConvertFrom-Json
    if ($resp.data -and $resp.data.hits) { return @($resp.data.hits) }
    return @()
}

function Get-Ranks($hits, $q, [int]$take) {
    $arr = @($hits | Select-Object -First $take)
    $rS = 0; $rL = 0; $tS = ''; $tL = ''
    for ($k = 0; $k -lt $arr.Count; $k++) {
        if ($rS -eq 0 -and (Test-Strict $arr[$k] $q)) { $rS = $k + 1; $tS = "$($arr[$k].fileName) > $($arr[$k].headingPath)" }
        if ($rL -eq 0 -and (Test-Loose $arr[$k] $q)) { $rL = $k + 1; $tL = "$($arr[$k].fileName) > $($arr[$k].headingPath)" }
    }
    return [pscustomobject]@{ rankStrict = $rS; rankLoose = $rL; hitStrict = $tS; hitLoose = $tL; nHits = $arr.Count }
}

$modes = @('BASE', 'DOCTYPE', 'HYBRID', 'REWRITE')
$modePrefix = @{ BASE = 'base'; DOCTYPE = 'doc'; HYBRID = 'hyb'; REWRITE = 'rw' }
$res = New-Object System.Collections.Generic.List[object]

foreach ($q in $queries) {
    $qTerms = Get-Terms $q.query
    $hitsBase = Invoke-Search $q.id $q.subjectId $q.query

    $rBase = Get-Ranks $hitsBase $q $TopK

    $hitsDoc = @($hitsBase | Sort-Object -Property @{ Expression = { [double]$_.score + $(if ($_.docType -eq 'CHAPTER_NOTE') { $DocTypeBoost } else { 0.0 }) }; Descending = $true })
    $rDoc = Get-Ranks $hitsDoc $q $TopK

    $scored = foreach ($h in $hitsBase) {
        [pscustomobject]@{ hit = $h; final = ([double]$h.score + $LexWeight * (Get-LexScore $h $qTerms)) }
    }
    $hitsHyb = @($scored | Sort-Object -Property final -Descending | ForEach-Object { $_.hit })
    $rHyb = Get-Ranks $hitsHyb $q $TopK

    $rRw = $null
    if ($rewriteMap.ContainsKey($q.query)) {
        $hitsRw = Invoke-Search $q.id $q.subjectId $rewriteMap[$q.query]
        $rRw = Get-Ranks $hitsRw $q $TopK
    }

    $res.Add([pscustomobject]@{
            id = $q.id; subjectId = $q.subjectId; query = $q.query
            nAccept = @($q.accept | Where-Object { $null -ne $_ }).Count
            nPool = $hitsBase.Count
            baseS = $rBase.rankStrict; baseL = $rBase.rankLoose
            docS = $rDoc.rankStrict; docL = $rDoc.rankLoose
            hybS = $rHyb.rankStrict; hybL = $rHyb.rankLoose
            rwS = $(if ($rRw) { $rRw.rankStrict } else { $null }); rwL = $(if ($rRw) { $rRw.rankLoose } else { $null })
            baseHit = $rBase.hitLoose; docHit = $rDoc.hitLoose; hybHit = $rHyb.hitLoose
            rwHit = $(if ($rRw) { $rRw.hitLoose } else { '' })
        })
}

function Stat($rows, $field) {
    $n = $rows.Count
    if ($n -eq 0) { return [pscustomobject]@{ Recall1 = 0; Recall3 = 0; Recall5 = 0; MRR = 0; N = 0 } }
    $r1 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 1 }).Count / $n
    $r3 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 3 }).Count / $n
    $r5 = ($rows | Where-Object { $_.$field -ge 1 -and $_.$field -le 5 }).Count / $n
    $mrr = 0.0
    foreach ($x in $rows) { if ($x.$field -gt 0) { $mrr += 1.0 / $x.$field } }
    $mrr = $mrr / $n
    [pscustomobject]@{ Recall1 = [math]::Round($r1, 4); Recall3 = [math]::Round($r3, 4); Recall5 = [math]::Round($r5, 4); MRR = [math]::Round($mrr, 4); N = $n }
}

$sb = New-Object System.Text.StringBuilder
function Out([string]$s) { [void]$sb.AppendLine($s); Write-Host $s }

Out ("===== Step 4 重排/混合检索对比  N={0}  Pool={1}  TopK={2}  MinScore={3} =====" -f $res.Count, $Pool, $TopK, $MinScore)
Out ("基线（PLAN §1.2，1316 片）：严格 R@1=0.6667 / MRR=0.7914；宽松 R@1=0.9167 / MRR=0.9583")
Out ("参数：DocTypeBoost=+{0}（CHAPTER_NOTE）；LexWeight={1}；改写命中 {2}/{3} 条" -f $DocTypeBoost, $LexWeight, (@($res | Where-Object { $null -ne $_.rwS }).Count), $res.Count)
Out ""
Out "--- 各手段指标（严格 / 宽松）---"
foreach ($m in $modes) {
    $fS = "$($modePrefix[$m])S"; $fL = "$($modePrefix[$m])L"
    $rows = $res
    if ($m -eq 'REWRITE') { $rows = @($res | Where-Object { $null -ne $_.rwS }) }
    $s1 = Stat $rows $fS
    $s2 = Stat $rows $fL
    Out ("{0,-8} N={1,-3} 严格 R@1={2} R@3={3} R@5={4} MRR={5} | 宽松 R@1={6} R@3={7} R@5={8} MRR={9}" -f `
            $m, $s1.N, $s1.Recall1, $s1.Recall3, $s1.Recall5, $s1.MRR, $s2.Recall1, $s2.Recall3, $s2.Recall5, $s2.MRR)
}
Out ""
Out "--- 分科（宽松口径 R@1）---"
foreach ($sid in 1, 2, 3, 4) {
    $rows = @($res | Where-Object { $_.subjectId -eq $sid })
    if ($rows.Count -eq 0) { continue }
    $b = Stat $rows 'baseL'; $d = Stat $rows 'docL'; $h = Stat $rows 'hybL'
    $rr = @($rows | Where-Object { $null -ne $_.rwL })
    $w = if ($rr.Count -gt 0) { (Stat $rr 'rwL').Recall1 } else { '-' }
    Out ("S{0}  BASE={1}  DOCTYPE={2}  HYBRID={3}  REWRITE={4}(n={5})" -f $sid, $b.Recall1, $d.Recall1, $h.Recall1, $w, $rr.Count)
}
Out ""
Out "--- 5 条残差（第三轮名单）在四种手段下的 rank（S/L = 严格/宽松；0 = Top-5 未命中）---"
foreach ($id in 'DS-04', 'DS-06', 'DS-07', 'DS-14', 'OS-13') {
    $r = $res | Where-Object { $_.id -eq $id }
    if ($null -eq $r) { continue }
    Out ("{0}  BASE={1}/{2}  DOCTYPE={3}/{4}  HYBRID={5}/{6}  REWRITE={7}/{8}   {9}" -f `
            $id, $r.baseS, $r.baseL, $r.docS, $r.docL, $r.hybS, $r.hybL, $r.rwS, $r.rwL, $r.query)
}
Out ""
Out "--- 宽松 rank>1 残差清单（逐手段）---"
foreach ($m in $modes) {
    $fL = "$($modePrefix[$m])L"
    $rows = $res
    if ($m -eq 'REWRITE') { $rows = @($res | Where-Object { $null -ne $_.rwL }) }
    $bad = @($rows | Where-Object { $_.$fL -gt 1 -or $_.$fL -eq 0 })
    Out ("{0}: {1} 条 -> {2}" -f $m, $bad.Count, (($bad | ForEach-Object { "$($_.id)(rank$($_.$fL))" }) -join ', '))
}
Out ""
Out "--- 逐条 rank 对比（BASE/DOC/HYB）---"
if ($Detail) {
    $res | Format-Table id, baseS, baseL, docS, docL, hybS, hybL, rwS, rwL, nPool -AutoSize | Out-String -Width 200 | ForEach-Object { Out $_ }
} else {
    Out (($res | ForEach-Object { "{0}:{1}/{2}->{3}/{4}->{5}/{6}" -f $_.id, $_.baseS, $_.baseL, $_.docS, $_.docL, $_.hybS, $_.hybL }) -join '  ')
}

$reportPath = Join-Path $PSScriptRoot '_rerank_report.txt'
[System.IO.File]::WriteAllText($reportPath, $sb.ToString(), (New-Object System.Text.UTF8Encoding($true)))
$outPath = Join-Path $PSScriptRoot '_rerank_result.jsonl'
$lines = foreach ($r in $res) { $r | ConvertTo-Json -Compress -Depth 3 }
[System.IO.File]::WriteAllLines($outPath, $lines, (New-Object System.Text.UTF8Encoding($false)))
Out ""
Out "报告: $reportPath"
Out "明细: $outPath"