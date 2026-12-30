$ErrorActionPreference = 'Stop'
$root = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\VesselPaper'
$evalPath = 'D:\graduation project\new\backstage\RuoYi-Vue-master\RuoYi-Vue-master\TESTRAG\eval\retrieval_eval.jsonl'

$kw = @{
    'DS-01' = @('线性表和顺序表')
    'DS-02' = @('线性表和顺序表','链表的操作')
    'DS-03' = @('栈概述','栈总结')
    'DS-04' = @('栈概述','栈总结','=队列')
    'DS-05' = @('二叉树遍历')
    'DS-06' = @('二叉排序树','树表查找','二叉查找')
    'DS-07' = @('二叉平衡树')
    'DS-08' = @('哈夫曼')
    'DS-09' = @('图的存储结构')
    'DS-10' = @('图遍历','=图的遍历')
    'DS-11' = @('最短路径')
    'DS-12' = @('有向无环图','关键路径')
    'DS-13' = @('散列表')
    'DS-14' = @('排序算法总结','=稳定性')
    'DS-15' = @()
    'CO-01' = @('计算机性能指标')
    'CO-02' = @('数制与编码','进制')
    'CO-03' = @('定点数的编码')
    'CO-04' = @('浮点数')
    'CO-05' = @('存储器的分类','=存储器概述')
    'CO-06' = @('=主存储器')
    'CO-07' = @('地址映射','=Cache概述','=高速缓冲存储器Cache')
    'CO-08' = @('虚拟存储器')
    'CO-09' = @('指令概述')
    'CO-10' = @('指令寻址','数据寻址')
    'CO-11' = @('指令集计算机')
    'CO-12' = @('微程序控制器')
    'CO-13' = @('指令流水线','流水线概述')
    'CO-14' = @('总线概述')
    'CO-15' = @('DMA')
    'OS-01' = @('操作系统概述')
    'OS-02' = @('进程与线程概述')
    'OS-03' = @('进程与线程概述','线程概述')
    'OS-04' = @('=※※调度算法')
    'OS-05' = @('信号量')
    'OS-06' = @('=死锁','死锁概述')
    'OS-07' = @('基本页存储管理')
    'OS-08' = @('基本页存储管理','请求分段存储管理')
    'OS-09' = @('段页式存储管理')
    'OS-10' = @('请求分页存储管理')
    'OS-11' = @('页面置换算法')
    'OS-12' = @('虚拟内存概述','=虚拟内存管理')
    'OS-13' = @('I/O概述','I/O软件层次结构')
    'OS-14' = @('磁盘调度算法')
    'OS-15' = @('文件结构','文件物理结构')
    'CN-01' = @('物理层基本概念','物理层传输单位')
    'CN-02' = @('编码和调制')
    'CN-03' = @('差错控制','循环冗余码')
    'CN-04' = @('=介质访问控制','动态划分信道')
    'CN-05' = @('数据链路层设备')
    'CN-06' = @('IP地址类别','子网划分')
    'CN-07' = @('路由选择与分组转发','网络层转发分组流程')
    'CN-08' = @('=拥塞控制')
    'CN-09' = @('建立连接：TCP三次握手')
    'CN-10' = @('UDP协议','TCP概述')
    'CN-11' = @('UDP协议','=TCP概述')
    'CN-12' = @('DNS')
    'CN-13' = @('文件传送协议','FTP')
    'CN-14' = @()
    'CN-15' = @()
}

$excludePath = @('数据结构及其操作总结')

function Norm([string]$s) {
    if ($null -eq $s) { return '' }
    return ($s -replace '[\$※\s]', '')
}

$exHeads = @{}
Get-ChildItem $root -Recurse -Filter *.md | Where-Object { $_.Name -like 'EX-*' } | ForEach-Object {
    $subj = if ($_.FullName -like '*\DS\*') { 1 } elseif ($_.FullName -like '*\CO\*') { 2 } elseif ($_.FullName -like '*\OS\*') { 3 } else { 4 }
    $entries = @()
    $stack = @('', '', '', '', '')
    foreach ($l in (Get-Content $_.FullName -Encoding UTF8)) {
        if ($l -match '^(#{1,4})\s+(.+)$') {
            $lvl = $matches[1].Length
            $txt = $matches[2].Trim()
            $stack[$lvl] = $txt
            for ($i = $lvl + 1; $i -le 4; $i++) { $stack[$i] = '' }
            if ($lvl -ge 2) {
                $path = (($stack[1..$lvl]) | Where-Object { $_ -ne '' }) -join ' > '
                $entries += [pscustomobject]@{ text = $txt; path = $path }
            }
        }
    }
    $exHeads["$subj|$($_.Name)"] = $entries
}

$lines = Get-Content $evalPath -Encoding UTF8 | Where-Object { $_.Trim() }
$outLines = New-Object System.Collections.Generic.List[string]
$stat = @{ total = 0; withAccept = 0; none = 0; nAccept = 0 }

foreach ($line in $lines) {
    $q = $line | ConvertFrom-Json
    $stat.total++
    $kws = $kw[$q.id]
    $found = New-Object System.Collections.Generic.List[object]
    if ($kws -and $kws.Count -gt 0) {
        foreach ($key in ($exHeads.Keys | Sort-Object)) {
            if ([int]($key -split '\|')[0] -ne $q.subjectId) { continue }
            $fname = ($key -split '\|')[1]
            foreach ($e in $exHeads[$key]) {
                $skip = $false
                foreach ($xp in $excludePath) { if ($e.path.Contains($xp)) { $skip = $true } }
                if ($skip) { continue }
                $nh = Norm $e.text
                foreach ($k in $kws) {
                    if ($k.StartsWith('=')) {
                        if ($nh -eq (Norm $k.Substring(1))) { $found.Add([pscustomobject]@{ file = $fname; heading = $e.text; path = $e.path }); break }
                    } elseif ($nh.Contains((Norm $k))) {
                        $found.Add([pscustomobject]@{ file = $fname; heading = $e.text; path = $e.path }); break
                    }
                }
            }
        }
    }
    $dedup = @{}
    $final = New-Object System.Collections.Generic.List[object]
    foreach ($a in $found) {
        $k2 = "$($a.file)|$($a.path)"
        if (-not $dedup.ContainsKey($k2)) {
            $dedup[$k2] = 1
            $final.Add([ordered]@{ file = $a.file; heading = $a.heading; headingPath = $a.path })
        }
    }

    $obj = [ordered]@{
        id = $q.id; subjectId = $q.subjectId; file = $q.file; section = $q.section; query = $q.query
        accept = $final
    }
    $outLines.Add(($obj | ConvertTo-Json -Compress -Depth 6))
    if ($final.Count -gt 0) { $stat.withAccept++; $stat.nAccept += $final.Count } else { $stat.none++ }

    if ($final.Count -gt 0) {
        "$($q.id)  +$($final.Count)"
        foreach ($a in $final) { "      $($a.file) > $($a.headingPath)" }
    } else {
        "$($q.id)  [NONE]  expect=$($q.file)#$($q.section)"
    }
}

$utf8 = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($evalPath, $outLines, $utf8)
""
"TOTAL=$($stat.total)  WITH_ACCEPT=$($stat.withAccept)  NONE=$($stat.none)  ACCEPT_ENTRIES=$($stat.nAccept)"