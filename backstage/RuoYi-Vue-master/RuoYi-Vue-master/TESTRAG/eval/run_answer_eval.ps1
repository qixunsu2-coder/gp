param(
    [string]$EvalPath = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\eval\retrieval_eval.jsonl',
    [string]$ChatPath = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\eval\_chat_result.jsonl',
    [int]$Dump = 0,
    [string]$OnlyIds = '',
    [double]$ClaimCov = 0.75,
    [double]$TermOk = 0.85
)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$stopChars = '的了是在和与或及等对为把被这那其之以就都也很更最可需要应能会从到上下中内外前后个条种些么什怎样吗呢吧啊'

$metaWords = New-Object System.Collections.Generic.HashSet[string]
foreach ($w in @(
        '依据', '据资', '资料', '料片', '片段', '具体', '体表', '通常', '例如', '区别', '定义', '特点', '过程',
        '包括', '包含', '用于', '以下', '上述', '综上', '可见', '因此', '所以', '如果', '主要', '相关', '进行',
        '给出', '列出', '说明', '注意', '一般', '往往', '需要', '应该', '明确', '综合', '核心', '根本', '又称',
        '指两', '维度', '判断', '支持', '特殊', '进一步', '思路', '本质', '依次', '对应', '相同', '不同', '如下',
        '第一', '第二', '第三', '第四', '第五', '首先', '其次', '最后', '此外', '另外', '但若', '若同', '一是',
        '二是', '三是', '可分', '要点', '小结', '总结', '答案', '题目', '问题', '内容', '可知', '由进', '于进'
    )) { [void]$metaWords.Add($w) }

$stopWords = @('the', 'and', 'of', 'vs', 'is', 'to', 'in', 'for', 'with', 'or', 'on', 'as', 'by', 'be', 'an', 'it', 'at', 'data', 'next')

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

function Test-Strict($refRow, $q) {
    if ($refRow.fileName -ne $q.file) { return $false }
    return (Test-Section $refRow.headingPath $q.section)
}

function Test-Loose($refRow, $q) {
    if (Test-Strict $refRow $q) { return $true }
    foreach ($a in @($q.accept | Where-Object { $null -ne $_ })) {
        if ($refRow.fileName -ne $a.file) { continue }
        $hp = Norm $refRow.headingPath
        $ap = Norm $a.headingPath
        if ($hp.EndsWith($ap)) { return $true }
    }
    return $false
}

function Get-ZhBigrams([string]$text) {
    $set = New-Object System.Collections.Generic.HashSet[string]
    foreach ($m in [regex]::Matches($text, '[\u4e00-\u9fa5]+')) {
        $run = $m.Value
        for ($p = 0; $p -lt $run.Length - 1; $p++) {
            $bg = $run.Substring($p, 2)
            $skip = $false
            foreach ($ch in $bg.ToCharArray()) { if ($stopChars.Contains([string]$ch)) { $skip = $true; break } }
            if ($skip) { continue }
            if ($metaWords.Contains($bg)) { continue }
            [void]$set.Add($bg)
        }
    }
    return $set
}

function Get-LatinTokens([string]$text) {
    $set = New-Object System.Collections.Generic.HashSet[string]
    foreach ($m in [regex]::Matches($text, '[A-Za-z][A-Za-z0-9_/\.\-]*')) {
        $tok = $m.Value.ToLower()
        if ($tok.Length -lt 2) { continue }
        if ($stopWords -contains $tok) { continue }
        [void]$set.Add($tok)
    }
    return $set
}

function Get-Numbers([string]$text) {
    $set = New-Object System.Collections.Generic.HashSet[string]
    foreach ($m in [regex]::Matches($text, '\d+(?:\.\d+)?')) { [void]$set.Add($m.Value) }
    return $set
}

function Get-Claims([string]$answer) {
    $body = $answer -replace '片段\d+', ' '
    $parts = $body -split '[。！？；\n]'
    $out = New-Object System.Collections.Generic.List[string]
    foreach ($p in $parts) {
        $c = $p -replace '[*`#>\[\]\|]', ' ' -replace '^[\s\-•·]+', '' -replace '\s+', ' '
        $c = $c.Trim()
        $zh = ([regex]::Matches($c, '[\u4e00-\u9fa5]')).Count
        $lat = ([regex]::Matches($c, '[A-Za-z]')).Count
        if (($zh + $lat) -ge 8) { $out.Add($c) }
    }
    return $out
}

$evalRows = Get-Content $EvalPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }
$chatRows = Get-Content $ChatPath -Encoding UTF8 | Where-Object { $_.Trim() } | ForEach-Object { $_ | ConvertFrom-Json }

$evalMap = @{}
foreach ($q in $evalRows) { $evalMap[$q.id] = $q }

$res = New-Object System.Collections.Generic.List[object]
$missMap = New-Object System.Collections.Generic.List[object]
$missFreq = @{}

foreach ($row in $chatRows) {
    $q = $evalMap[$row.id]
    if ($null -eq $q) { continue }

    $refRows = @($row.refs)
    $nRefs = $refRows.Count

    $refStrictCorrect = 0
    $refLooseCorrect = 0
    foreach ($refRow in $refRows) {
        if (Test-Strict $refRow $q) { $refStrictCorrect++ }
        if (Test-Loose $refRow $q) { $refLooseCorrect++ }
    }
    $sampleStrict = ($refStrictCorrect -gt 0)
    $sampleLoose = ($refLooseCorrect -gt 0)

    $rank1Strict = $false
    $rank1Loose = $false
    if ($nRefs -gt 0) {
        $rank1Strict = Test-Strict $refRows[0] $q
        $rank1Loose = Test-Loose $refRows[0] $q
    }

    $markSet = New-Object System.Collections.Generic.HashSet[int]
    foreach ($m in [regex]::Matches($row.answer, '片段(\d+)')) { [void]$markSet.Add([int]$m.Groups[1].Value) }
    $citedIdx = @($markSet | Sort-Object)
    $citedTotal = 0
    $citedStrictCorrect = 0
    $citedLooseCorrect = 0
    $outOfRange = 0
    foreach ($n in $citedIdx) {
        if ($n -lt 1 -or $n -gt $nRefs) { $outOfRange++; continue }
        $citedTotal++
        $cr = $refRows[$n - 1]
        if (Test-Strict $cr $q) { $citedStrictCorrect++ }
        if (Test-Loose $cr $q) { $citedLooseCorrect++ }
    }

    $evidence = (($refRows | ForEach-Object { "$($_.headingPath)`n$($_.content)" }) -join "`n")
    $evNorm = $evidence -replace '\s', ''
    $ansClean = $row.answer -replace '片段\d*', ' ' -replace '资料片段', ' '

    $zhSet = Get-ZhBigrams $ansClean
    $latSet = Get-LatinTokens $ansClean
    $numSet = Get-Numbers $ansClean

    $zhFound = 0; $latFound = 0; $numFound = 0
    $missTerms = New-Object System.Collections.Generic.List[string]
    foreach ($t in $zhSet) {
        if ($evNorm.Contains($t)) { $zhFound++ }
        else { if ($missFreq.ContainsKey($t)) { $missFreq[$t]++ } else { $missFreq[$t] = 1 }; if ($missTerms.Count -lt 12) { $missTerms.Add($t) } }
    }
    foreach ($t in $latSet) {
        if ($evNorm.ToLower().Contains($t)) { $latFound++ }
        else { if ($missFreq.ContainsKey($t)) { $missFreq[$t]++ } else { $missFreq[$t] = 1 }; if ($missTerms.Count -lt 12) { $missTerms.Add($t) } }
    }
    foreach ($t in $numSet) {
        if ($evNorm.Contains($t)) { $numFound++ }
        else { if ($missFreq.ContainsKey($t)) { $missFreq[$t]++ } else { $missFreq[$t] = 1 }; if ($missTerms.Count -lt 12) { $missTerms.Add($t) } }
    }

    $termTotal = $zhSet.Count + $latSet.Count + $numSet.Count
    $termFound = $zhFound + $latFound + $numFound
    $termCov = if ($termTotal -gt 0) { [math]::Round($termFound / $termTotal, 4) } else { 1.0 }

    $claims = Get-Claims $row.answer
    $claimTotal = $claims.Count
    $claimSupported = 0
    $claimCovSum = 0.0
    foreach ($c in $claims) {
        $cSet = Get-ZhBigrams $c
        $cNum = Get-Numbers $c
        $cFound = 0
        foreach ($t in $cSet) { if ($evNorm.Contains($t)) { $cFound++ } }
        $cCov = if ($cSet.Count -gt 0) { $cFound / $cSet.Count } else { 1.0 }
        $numAll = $true
        foreach ($n in $cNum) { if (-not $evNorm.Contains($n)) { $numAll = $false; break } }
        $claimCovSum += $cCov
        if ($cCov -ge $ClaimCov -and $numAll) { $claimSupported++ }
    }
    $claimRate = if ($claimTotal -gt 0) { [math]::Round($claimSupported / $claimTotal, 4) } else { 1.0 }
    $claimCovAvg = if ($claimTotal -gt 0) { [math]::Round($claimCovSum / $claimTotal, 4) } else { 1.0 }

    $res.Add([pscustomobject]@{
            id = $row.id; subjectId = $q.subjectId; query = $row.query
            nRefs = $nRefs
            refStrictCorrect = $refStrictCorrect; refLooseCorrect = $refLooseCorrect
            sampleStrict = $sampleStrict; sampleLoose = $sampleLoose
            rank1Strict = $rank1Strict; rank1Loose = $rank1Loose
            citedTotal = $citedTotal; citedStrictCorrect = $citedStrictCorrect; citedLooseCorrect = $citedLooseCorrect
            outOfRange = $outOfRange
            zhTotal = $zhSet.Count; zhFound = $zhFound; latTotal = $latSet.Count; latFound = $latFound
            numTotal = $numSet.Count; numFound = $numFound
            termTotal = $termTotal; termFound = $termFound; termCov = $termCov
            claimTotal = $claimTotal; claimSupported = $claimSupported; claimRate = $claimRate; claimCovAvg = $claimCovAvg
            missTerms = ($missTerms -join ',')
        })
    if (-not $sampleLoose -or $termCov -lt $TermOk -or $claimRate -lt 1.0) { $missMap.Add($row.id) }
}

$n = $res.Count
$sumRefs = ($res | Measure-Object -Property nRefs -Sum).Sum
$sumRefStrict = ($res | Measure-Object -Property refStrictCorrect -Sum).Sum
$sumRefLoose = ($res | Measure-Object -Property refLooseCorrect -Sum).Sum
$sumCited = ($res | Measure-Object -Property citedTotal -Sum).Sum
$sumCitedStrict = ($res | Measure-Object -Property citedStrictCorrect -Sum).Sum
$sumCitedLoose = ($res | Measure-Object -Property citedLooseCorrect -Sum).Sum
$sumOutOfRange = ($res | Measure-Object -Property outOfRange -Sum).Sum

$accStrict = [math]::Round((@($res | Where-Object { $_.sampleStrict }).Count) / $n, 4)
$accLoose = [math]::Round((@($res | Where-Object { $_.sampleLoose }).Count) / $n, 4)
$refAccStrict = [math]::Round($sumRefStrict / $sumRefs, 4)
$refAccLoose = [math]::Round($sumRefLoose / $sumRefs, 4)
$citedAccStrict = [math]::Round($sumCitedStrict / $sumCited, 4)
$citedAccLoose = [math]::Round($sumCitedLoose / $sumCited, 4)
$citedSampleStrict = [math]::Round((@($res | Where-Object { $_.citedTotal -gt 0 -and $_.citedStrictCorrect -eq $_.citedTotal }).Count) / $n, 4)
$citedSampleLoose = [math]::Round((@($res | Where-Object { $_.citedTotal -gt 0 -and $_.citedLooseCorrect -eq $_.citedTotal }).Count) / $n, 4)
$rank1StrictRate = [math]::Round((@($res | Where-Object { $_.rank1Strict }).Count) / $n, 4)
$rank1LooseRate = [math]::Round((@($res | Where-Object { $_.rank1Loose }).Count) / $n, 4)

$termCovAvg = [math]::Round(($res | Measure-Object -Property termCov -Average).Average, 4)
$termOkRate = [math]::Round((@($res | Where-Object { $_.termCov -ge $TermOk }).Count) / $n, 4)
$numAllRate = [math]::Round((@($res | Where-Object { $_.numTotal -eq 0 -or $_.numFound -eq $_.numTotal }).Count) / $n, 4)
$claimRateAvg = [math]::Round(($res | Measure-Object -Property claimRate -Average).Average, 4)
$claimAllRate = [math]::Round((@($res | Where-Object { $_.claimRate -eq 1.0 }).Count) / $n, 4)
$claimCovAvgAll = [math]::Round(($res | Measure-Object -Property claimCovAvg -Average).Average, 4)
$sumClaims = ($res | Measure-Object -Property claimTotal -Sum).Sum
$sumClaimSupported = ($res | Measure-Object -Property claimSupported -Sum).Sum
$claimMicro = [math]::Round($sumClaimSupported / $sumClaims, 4)
$sumZh = ($res | Measure-Object -Property zhTotal -Sum).Sum
$sumZhFound = ($res | Measure-Object -Property zhFound -Sum).Sum
$sumLat = ($res | Measure-Object -Property latTotal -Sum).Sum
$sumLatFound = ($res | Measure-Object -Property latFound -Sum).Sum
$sumNum = ($res | Measure-Object -Property numTotal -Sum).Sum
$sumNumFound = ($res | Measure-Object -Property numFound -Sum).Sum

$sb = New-Object System.Text.StringBuilder
function Out([string]$s) { [void]$sb.AppendLine($s); Write-Host $s }

Out ("===== 答案层评测（Step 3） N={0}  TopK=5  MinScore=0.6  输入=_chat_result.jsonl =====" -f $n)
Out "口径声明：基准 = 宽松口径 R@1 0.9167 / MRR 0.9583（PLAN §1.2，1316 片基线）；严格口径同表 0.6667 / 0.7914"
Out "判定复用 run_eval.ps1 的 Test-Strict / Test-Loose（同一 accept 集合，headingPath 后缀匹配）"
Out ""
Out "--- 指标 1：引用正确率（refs 列表口径，与 Step 3 定义一致）---"
Out ("样本级：严格={0}  宽松={1}   （基准：严格 0.6667 / 宽松 0.9167）" -f $accStrict, $accLoose)
Out ("条  级：严格={0}（{1}/{2}）  宽松={3}（{4}/{5}）" -f $refAccStrict, $sumRefStrict, $sumRefs, $refAccLoose, $sumRefLoose, $sumRefs)
Out ""
Out "--- 指标 1c：引用正确率（rank-1 口径，与检索 R@1 同口径可比）---"
Out ("样本级：严格={0}  宽松={1}   （检索基线 R@1：严格 0.6667 / 宽松 0.9167）" -f $rank1StrictRate, $rank1LooseRate)
Out "说明：refs[0] 即检索 Top-1 命中，references 由服务端直接复用检索对象，故本口径恒等于检索 R@1"
Out ""
Out "--- 指标 1b：答案标注引用（[片段N]）口径 ---"
Out ("样本级（全部标注均正确）：严格={0}  宽松={1}" -f $citedSampleStrict, $citedSampleLoose)
Out ("条  级：严格={0}（{1}/{2}）  宽松={3}（{4}/{5}）  越界标注={6}" -f $citedAccStrict, $sumCitedStrict, $sumCited, $citedAccLoose, $sumCitedLoose, $sumCited, $sumOutOfRange)
Out ""
Out "--- 指标 2：忠实度（术语/数值支持率，半自动）---"
Out ("平均术语支持率 termCov={0}   达标率(termCov>={1})={2}" -f $termCovAvg, $TermOk, $termOkRate)
Out ("  中文二元术语：{0}/{1} = {2}" -f $sumZhFound, $sumZh, ([math]::Round($sumZhFound / $sumZh, 4)))
Out ("  英文术语：{0}/{1} = {2}" -f $sumLatFound, $sumLat, ([math]::Round($sumLatFound / $sumLat, 4)))
Out ("  数值：{0}/{1} = {2}   数值全对样本占比={3}" -f $sumNumFound, $sumNum, ([math]::Round($sumNumFound / $sumNum, 4)), $numAllRate)
Out ("陈述级（句/分点）：micro={0}（{1}/{2}）  macro={3}  全支持样本占比={4}  平均句覆盖={5}（阈值 cov>={6}）" -f $claimMicro, $sumClaimSupported, $sumClaims, $claimRateAvg, $claimAllRate, $claimCovAvgAll, $ClaimCov)
Out ""
Out "--- 未支持术语 Top-20（区分「改写/概括」与「幻觉」用）---"
Out (($missFreq.GetEnumerator() | Sort-Object Value -Descending | Select-Object -First 20 | ForEach-Object { "{0}={1}" -f $_.Key, $_.Value }) -join '  ')
Out ""
Out "--- 分科（宽松口径）---"
foreach ($sid in 1, 2, 3, 4) {
    $sub = @($res | Where-Object { $_.subjectId -eq $sid })
    if ($sub.Count -eq 0) { continue }
    $subAcc = [math]::Round((@($sub | Where-Object { $_.sampleLoose }).Count) / $sub.Count, 4)
    $subCov = [math]::Round(($sub | Measure-Object -Property termCov -Average).Average, 4)
    $subClaim = [math]::Round(($sub | Measure-Object -Property claimRate -Average).Average, 4)
    Out ("S{0}  引用正确率(宽松)={1}  termCov={2}  claimRate={3}" -f $sid, $subAcc, $subCov, $subClaim)
}
Out ""
Out ("--- 需复核清单（引用不达标 / termCov<{0} / 有未支持陈述）---" -f $TermOk)
Out "共 $($missMap.Count) 条"
foreach ($id in $missMap) {
    $r = $res | Where-Object { $_.id -eq $id }
    Out ("{0}  loose={1}  termCov={2}  claimRate={3}  miss=[{4}]" -f $r.id, $r.sampleLoose, $r.termCov, $r.claimRate, $r.missTerms)
}

$idList = @($OnlyIds -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
if ($Dump -gt 0 -or $idList.Count -gt 0) {
    $pick = if ($idList.Count -gt 0) { $chatRows | Where-Object { $idList -contains $_.id } } else { $chatRows | Select-Object -First $Dump }
    foreach ($row in $pick) {
        $r = $res | Where-Object { $_.id -eq $row.id }
        $q = $evalMap[$row.id]
        Out ""
        Out ("================ {0} | {1} ================" -f $row.id, $row.query)
        Out ("expect = {0}#{1}  |  nAccept={2}" -f $q.file, $q.section, @($q.accept | Where-Object { $null -ne $_ }).Count)
        Out "【答案】"
        Out $row.answer
        Out "【引用列表】"
        $i = 0
        foreach ($refRow in @($row.refs)) {
            $i++
            $sStrict = Test-Strict $refRow $q
            $sLoose = Test-Loose $refRow $q
            Out ("  [{0}] score={1:N4} strict={2} loose={3} {4} > {5}" -f $i, $refRow.score, $sStrict, $sLoose, $refRow.fileName, $refRow.headingPath)
        }
        Out ("termCov={0} ({1}/{2})  claimRate={3} ({4}/{5})  miss=[{6}]" -f $r.termCov, $r.termFound, $r.termTotal, $r.claimRate, $r.claimSupported, $r.claimTotal, $r.missTerms)
        Out "【引用片段原文（每条截 600 字）】"
        $j = 0
        foreach ($refRow in @($row.refs)) {
            $j++
            $c = ($refRow.content -replace "`r`n", "`n")
            if ($c.Length -gt 600) { $c = $c.Substring(0, 600) + '…' }
            Out ("  <<片段{0}>> {1}" -f $j, $c)
        }
    }
}

$outPath = Join-Path $PSScriptRoot '_answer_result.jsonl'
$lines = foreach ($r in $res) { $r | ConvertTo-Json -Compress -Depth 4 }
[System.IO.File]::WriteAllLines($outPath, $lines, (New-Object System.Text.UTF8Encoding($false)))

$reportPath = Join-Path $PSScriptRoot '_answer_report.txt'
[System.IO.File]::WriteAllText($reportPath, $sb.ToString(), (New-Object System.Text.UTF8Encoding($true)))
""
"结果已写入: $outPath"
"报告已写入: $reportPath"