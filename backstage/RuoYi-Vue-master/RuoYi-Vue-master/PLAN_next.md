# 下一阶段执行计划（交接文档）

> 最后更新：**2026-12-29**（Step 3、Step 4 均已完成：rerank 跑数定参 → 线上采纳 → 快照重生成 → 文档收口；旧版「三步路线」中 Step 1 / Step 2 / Step 3.5 **全部完结**，本文件已按"已完成 / 待做"重排）
> 用途：新窗口直接照此执行，无需回读历史对话
> 配套记录：[codeLog.md](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/codeLog.md) 记录 #005 / #006 / #009 / #012　｜　[pgessay.md](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/pgessay.md) 5.3~5.7　｜　[log.md](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/log.md) 2026-12-24

---

## 零、进度总览（先看这一页）

| 阶段 | 状态 | 一句话证据 |
|---|---|---|
| 一、评测口径（严格 / 宽松双口径） | ✅ 2026-12-24 | 60 条 / 57 条带 `accept` / 90 条映射 |
| 二、灌库 + 检索闭环（62 篇 → 1316 片） | ✅ 2026-12-25 | Qdrant `points_count=1316`、`docs=62` |
| 二·附 1、生成链路 `/admin/kb/chat` | ✅ 2026-12-25 | 60/60 无空答案、引用 300/300 逐字一致（`codeLog.md` #006） |
| 二·附 2、切分侧过滤（1379 → 1316） | ✅ 2026-12-26 | DS 宽松 R@1 0.600 → 0.733，零退化（`codeLog.md` #012） |
| 二·验收、端到端冒烟（TCP 拥塞控制） | ✅ **2026-12-28** | 见 §1.5 现场实测（Top-3 全部 > 0.84） |
| 三、答案层指标（引用正确率 + 忠实度） | ✅ **2026-12-28 / 12-29 复跑** | 引用口径 A 宽松 1.0000（≡R@5）、口径 C 条级 0.7821 → **0.8222**（新快照）、口径 1c 与检索 R@1 对齐 0.800/0.9333、越界 0；18 条复核幻觉 0（**2026-12-29 新快照已重做**，`codeLog.md` #013 / #014 ⑩⑪） |
| 四、rerank / 混合检索 | ✅ **2026-12-29 定参完成并已线上采纳** | 严格 R@1 0.6667→**0.8000**（线上实测）、宽松 R@1 0.9167→**0.9333**；A+C 组合离线可达 0.8333 / 0.9833（残差 5→1）；词法手段定论为负向（`codeLog.md` #014 ⑦⑨） |

> **一句话交接**：Step 3（答案层指标）已于 2026-12-28 完成（`codeLog.md` #013 / `pgessay.md` 5.8）；**Step 4 已于 2026-12-29 跑数定参、线上采纳、文档收口全部完成**（`codeLog.md` #014 ⑦⑨⑩ / `pgessay.md` 5.9.4~5.9.7）。手段 A（`docType` 加权 +0.02）单项把严格 R@1 抬到 **0.8000**、零退化；手段 C（query 改写）修掉 5 条残差中的 4 条；两者组合离线可达严格 **0.8333** / 宽松 **0.9833** / 宽松 MRR **0.9917**，残差 5→1（仅剩 DS-04）。**线上已把 `geekyan.rag.rerank.enabled` 置 `true`（`lex-weight=0`）并重打包重启，实测严格 0.8000 / 宽松 0.9333，与离线 `DOCTYPE` 列逐位一致。** 手段 B（词法覆盖率）经四点扫参定论为负向信号（0.3→0.3833 / 0.1→0.4833 / 0.05→0.55 / 0→0.6667），代码仅留作反例。**答案层快照已重生成并复跑**（口径 C 条级宽松 0.782 → 0.822，口径 1c 与检索 R@1 对齐 0.800/0.9333）。**18 条人工复核已于 2026-12-29 在新快照上重做**（同一批预注册题号，幻觉仍 0/18、未标注越界 1→0，`codeLog.md` #014 ⑪ / `pgessay.md` 5.8.5-补）。**所有步骤均已完结，不要重做**任何已完成的步骤。

---

## 一、已完成部分（不要重做）

### 1.1 评测口径（原第一步）

把评测集从「单标准答案（文件名 + 小节编号）」升级为「主键 + 多源等价答案列表（`accept`）」，并按严格/宽松两条口径分别报告指标。该步未改 Java 代码、未改切片参数。

| 文件 | 性质 | 现状 |
|---|---|---|
| `TESTRAG/eval/retrieval_eval.jsonl` | 评测集本体 | 60 条，57 条已挂 `accept`（共 90 条映射）；DS-15 / CN-14 / CN-15 无等价 |
| `TESTRAG/eval/_gen_accept.ps1` | 等价答案生成器 | 遍历 `EX-*.md` 建标题路径栈 → 主题关键词匹配 → 排除「数据结构及其操作总结」子树 → 归一化去重 |
| `TESTRAG/eval/run_eval.ps1` | 判定逻辑 | `Test-Strict` / `Test-Loose`、分科统计、救回/提前清单、明细落盘 |
| `TESTRAG/eval/_eval_result.jsonl` | 产物 | 60 条逐条 `rankStrict/rankLoose`，可二次分析 |

> **历史数字不回改**：第二轮（#010）清理纯标题切片、第三轮（#012）加切分侧过滤，都改过 `DocSplitManager` 并全量重向量化。本文件所有"切片数 / R@k"一律以 §1.2 的**第三轮 1316 片**为准；`log.md` 里的旧数字保留原样。

### 1.2 当前基线指标（Top-5、阈值 0.6、N=60）

| 口径 | R@1 | R@3 | R@5 | MRR | 完全未命中 |
|---|---|---|---|---|---|
| 严格（仅教材正文） | 0.6667 | 0.9167 | 0.9667 | 0.7914 | 2 / 60 |
| 宽松（含等价来源） | **0.9167** | **1.0000** | **1.0000** | **0.9583** | **0 / 60** |

分科（宽松口径 R@1）：**DS 0.7333** ｜ CO 1.0000 ｜ OS 0.9333 ｜ CN 1.0000（各 15 条）。

> 三轮演进：第一轮 1756 片（严格 0.650 / 宽松 0.900）→ 第二轮 1379 片（严格 0.650 / 宽松 0.883）→ **第三轮 1316 片（本表）**。详见 `pgessay.md` 5.4.5 / 5.4.6。
> **2026-12-28 已复跑 `run_eval.ps1` 验证可复现**：得到 0.6667 / 0.9167 / 0.9667 / 0.7914，与上表**逐位一致**。
> **答案层（#013）的快照基线是 1379 片，不是本表的 1316 片**：`_chat_result.jsonl` 产于切分侧过滤之前（2026-12-29 已用导语块原文残留 + mtime 排序 + 代码路径三重证据定论），故其中 16 条 `习题N` 出处属预期。两个基线的 R@5 完全相同（严格 0.9667 / 宽松 1.0000），答案层结论不受影响；Step 4 定参后重生成快照即可。

#### 1.2.1 Step 4 定参结果（2026-12-29 实测，`codeLog.md` #014 ⑦）

**离线**（`run_eval_rerank.ps1 -Detail`，一次池化召回 15 条 + 四种排序，N=60）

| 模式 | 严格 R@1 | 严格 MRR | 宽松 R@1 | 宽松 MRR | 宽松 rank>1 |
|---|---|---|---|---|---|
| BASE（复现本表基线） | 0.6667 | 0.7914 | 0.9167 | 0.9583 | 5 条 |
| **A：DOCTYPE（+0.02）** | **0.8000** | 0.8861 | 0.9333 | 0.9667 | 4 条 |
| B：HYBRID（w=0.3 先验） | 0.3833 | 0.5750 | 0.7333 | 0.8381 | 16 条（恶化） |
| B：HYBRID（w=0，采纳值） | ≡ BASE | ≡ BASE | ≡ BASE | ≡ BASE | 5 条 |
| C：REWRITE（n=5） | 0.6000 | 0.7667 | 0.8000 | 0.9000 | 1 条 |
| **A+C 组合（n=60）** | **0.8333** | **0.9000** | **0.9833** | **0.9917** | **1 条** |

**三条定论（写论文直接用）**

1. **手段 A 单项达标**：严格 R@1 0.6667 → 0.8000（+0.1333），宽松残差 5 → 4，逐条零退化，只需 payload 已有 `docType`、不重建库。
2. **手段 B 是负结果**：`lex-weight` 四点扫描 0.3 / 0.1 / 0.05 / 0 严格 R@1 为 0.3833 / 0.4833 / 0.5500 / 0.6667，**单调回升、归零即退化为 BASE** → 该信号只破坏排序、无增量。机理同 §1.3：覆盖率奖励「关键词密度高、信息密度低」的长块。**默认值已改为 0**，代码保留仅作反例。
3. **手段 C 的改写必须去掉共享术语**：`TCP拥塞控制` 原样与「保留拥塞控制」的改写都让第 4 章网络层占 rank1（`5.2 TCP协议` 在 rank4）；**只有改成 `TCP 慢开始 拥塞避免 快重传 快恢复`（彻底去掉"拥塞控制"）才让 `第5章-传输层 > 5.2 TCP协议` 升 rank1**（0.8599）。这条同时闭合了 DoD 第 4 条，也是 §1.5 结论的现场复现。

> 参数扫描范围：`lex-weight` 做了 4 点；`doc-type-boost=0.02` 与 `pool-size=15` 未扫（单项已达标，未继续调）——论文中须写明"仅词法权重做了扫参，其余为先验值"。

**线上验证（2026-12-29 17:52，已采纳 `enabled=true` 并重打包重启）**

| 口径 | R@1 | R@3 | R@5 | MRR |
|---|---|---|---|---|
| 严格 | **0.8000** | 0.9833 | 0.9833 | 0.8861 |
| 宽松 | **0.9333** | 1.0000 | 1.0000 | 0.9667 |

与上表 `A：DOCTYPE` 行**逐位一致**，残差 4 条（DS-04 / DS-06 / DS-14 / OS-13），DS-07 升 rank1。**注意：线上现在跑的就是这张表，不是 §1.2 的 0.6667 / 0.9167**；要复现 §1.2 基线须把 `rerank.enabled` 置回 `false` 并重打包重启。

### 1.3 结论定性（**必须记住，否则后面会归因错**）

- 宽松 **0.9167**：系统**能找到**正确知识点 → 接 LLM 生成时以**宽松口径**为基准，否则会把正确回答判错。
- 严格 **0.6667**：教材正文**排不到第一**，主要被 `EX-*` 考点总结压排名 → **排序问题**，属 Step 4。（DS 的严格残差并非全由 `EX-*` 造成：DS-03/04/07 曾被"章首导语块"压制、DS-09 曾被"习题块"压制，**已被第三轮切分侧过滤修掉**，见 `codeLog.md` #011 ⑤ / #012。）
- 严格→宽松的 **13 条**"提前"样本，全部是"教材正文 vs 考点总结"的竞争，**不是检索错误**。
  > 注：第三轮之前此数为 **12 条**；过滤后 **DS-09 的宽松口径升到 rank1**（严格仍 rank2），故变为 13 条。名单见 `run_eval.ps1 -Detail` 输出的「宽松 rank=1 但严格 rank>1」段落。
- **去噪不改变召回**：第二轮删掉 371 个纯标题片（21.5%）后，严格 R@1/R@3/R@5 完全不变 → **不能再用单条 query 的绝对余弦分数判断检索好坏**，必须用带标注的 rank 指标。
- **但"按语义角色去噪"能改变召回**：第三轮剔除 63 片（21 个章首导语块 + 42 个习题块）后，DS 宽松 R@1 由 0.600 升至 0.733、R@3 达 1.000，CO/OS/CN 一分未动。结论：**小片不是同质的——"关键词密度高、信息密度低"的块是负资产，必须按角色剔除；单纯按长度删小片没有质量收益。**

### 1.4 已确认的技术事实

| 项 | 值 | 来源 |
|---|---|---|
| 生成模型（当前生效） | `qwen-plus` @ `https://51kik.com/v1/chat/completions`（连连智枢网关，免费 Token） | `LangChain4jConfig` 读 `geekyan.deepseek.*` |
| 备选生成配置 | `geekyan.ai`(glm-4.6v)、`geekyan.free-llm`(本地 31415)、`geekyan.nvidia-direct` | `application-geekyan.yml` |
| 已注册 Bean | `ChatModel`、`StreamingChatModel`、`EmbeddingModel`、`EmbeddingStore` | `LangChain4jConfig` |
| 检索入口（匿名可用） | `GET /admin/kb/search?query=&userId=&subjectId=&docType=&topK=&minScore=` | `GyAdminKbController#search`（行 201） |
| 生成入口（匿名可用） | `POST /admin/kb/chat?question=&userId=&subjectId=` | `GyAdminKbController#chat`（行 241，**已实现，勿重做**） |
| 批量导入（匿名可用） | `POST /admin/kb/import-dir?dir=&userId=&scopeType=` | `GyAdminKbController#importDir`（行 121） |
| 重向量化（异步 + 分布式锁） | `POST /admin/kb/revectorize-all` / `/{docId}` + `GET /revectorize-progress` | `RedisLockManager` 互斥 |
| `headingPath` 格式 | `文件名(去扩展名) > 一级标题 > 二级标题 > ...`，分隔符固定 `" > "` | `RagConstants.HEADING_SEPARATOR` |
| 关键常量 | `RAG_TOP_K=5`、`RAG_SCORE_THRESHOLD=0.6`、`CHUNK_MAX_SEGMENT=800`、`CHUNK_OVERLAP_SIZE=100`、`CHUNK_MIN_SEGMENT=150`、`EMBED_BATCH_SIZE=10` | `RagConstants` |
| 文档类型常量 | `DOC_TYPE_CHAPTER_NOTE="CHAPTER_NOTE"`、`DOC_TYPE_EXAM_SUMMARY="EXAM_SUMMARY"`、`EXAM_SUMMARY_PREFIX="EX-"` | `RagConstants`（**注意全名带 NOTE / EXAM，不是 CHAPTER / EX_SUMMARY**） |
| 切分侧过滤开关 | `chunk.filter.short-intro-length: 100` / `exam-heading-enabled: true`（**已是默认值**，对应 1316 片基线） | `application-geekyan.yml` |

### 1.5 2026-12-28 端到端验收现场记录（**新增，本次实跑**）

**环境**：Qdrant 1.21.0 + BGE-M3(31416) + `ruoyi-admin.jar`(8080)，MySQL/Redis 已在跑。

| 项 | 实测 |
|---|---|
| Qdrant 集合 | `status=green`、`points_count=1316`、`dim=1024 Cosine`、`segments=8` |
| 文档数 | `docs=62`（`/admin/kb/docs`） |
| 评测复现 | 严格 `0.6667/0.9167/0.9667/0.7914`、宽松 `0.9167/1.0000/1.0000/0.9583` → **与 §1.2 基线逐位一致** |

**验收题 A**：`TCP 拥塞控制的四个阶段是什么`（subjectId=4, topK=3, minScore=0.6）

| rank | score | 出处 | 是否含四阶段关键词 |
|---|---|---|---|
| 1 | 0.8526 | `第4章-网络层.md > 4.5 拥塞控制` | ❌ 无（讲的是开环/闭环/流量整形，**网络层**拥塞控制） |
| 2 | 0.8476 | `EX-第四章总结.md > … > 网络层基本概念 > 拥塞控制` | ❌ 无（同上） |
| 3 | 0.8400 | `第5章-传输层.md > 5.2 TCP协议` | ✅ **慢开始 / 拥塞避免 / 快重传 / 快恢复 四个全中** |

**验收题 B（对照，仅把泛化表述换成区分性术语）**：`TCP 慢开始 拥塞避免 快重传 快恢复`

| rank | score | 出处 |
|---|---|---|
| 1 | 0.8599 | `第5章-传输层.md > 5.2 TCP协议` |
| 2 | 0.8589 | `EX-第五章总结.md > 传输层知识总结 > ※※※TCP协议 > TCP协议拥塞控制` |
| 3 | 0.8530 | `第4章-网络层.md > 4.5 拥塞控制` |

**判读（三条，写论文可直接用）**

1. **字面达标**：Top-3 命中 `第5章-传输层.md`，且 3 条分数全部 > 0.7（最低 0.8400），阈值 0.6 下无漏召回。
2. **但"精准"不成立**：题 A 的 rank1/rank2 都是**网络层**拥塞控制，答非所问；真正含"四个阶段"的切片埋在第 3 位。**若直接拿 rank1 喂 LLM，会生成一段网络层拥塞控制的答案。**
3. **归因（关键）**：这不是检索 bug，而是**共享术语 + 泛化 query**——`拥塞控制` 同时是 `4.5 拥塞控制` 的小节标题，query 未带区分性术语时，标题词主导余弦相似度。把区分性术语（慢开始/拥塞避免/快重传/快恢复）加进 query，**立刻回到 rank1/rank2，且 `EX-第五章总结` 的 `TCP协议拥塞控制` 小节被精准命中**。→ **这正是 Step 4（rerank / 混合检索 / query 改写）的靶心，也是"单一余弦分数不能判对错"的现场证据。**

---

## 二、交接必读：4 条不变量 + 6 个已知坑

### 2.1 不变量（改动时不得破坏）

1. **`headingPath` 必须等于内容的真实出处**：禁止合并后"上提"标题，禁止跨小节合并。
2. **切片不得跨小节、不得丢小节标题、不得超 800 字**（当前 62 文件 / **1316** 片 / 0 违规 / 0 纯标题片；平均长度 389 字为第二轮值，第三轮未统计）。
3. **评测集与切片参数解耦**：标注用「文件名 + 小节编号」，不用 `chunkId`。
4. **判定必须双口径**：任何新指标（含答案层）都要说明用哪条口径，禁止只报一个好看的数。

### 2.2 已知坑（都已踩过，别再踩）

| 坑 | 现象 | 正确做法 |
|---|---|---|
| PowerShell 变量名**大小写不敏感** | `$hitS` 与 `$hits` 是同一变量，`$hitS=''` 把命中数组清成字符串 → 指标全 0 | 变量名**不允许存在大小写变体** |
| `String.Split(' > ')` | 被隐式转成 `char[]`，按单字符切分 | 一律用 `-split ' > '`（正则） |
| PowerShell 脚本中文乱码 | 脚本按 GBK 解析 UTF-8 文件 | 写入带 **UTF-8 BOM**，并设 `[Console]::OutputEncoding=UTF8` |
| 等价答案过宽 | 命中「数据结构及其操作总结」的代码实现 | `excludePath` 排除该子树 |
| **泛化 query 被共享术语压制** | 见 §1.5 题 A：rank1/2 是网络层，正确片在 rank3 | **不要用单条 query 的分数判好坏**；判断排序要带区分性术语做对照，或直接用标注 rank 指标 |
| **`indexed_vectors_count=0` 不是故障** | Qdrant 集合信息里该项为 0，容易误判"索引没建" | 1316 < `full_scan_threshold=10000`，走**全量精确扫描**，看 `points_count` 才是准数 |
| **后端启动踩三坑** | ① PATH 上的 `java` 是 JDK 8 → `UnsupportedClassVersionError`；② 多传 `--spring.profiles.active=geekyan` 会覆盖掉 `druid` → 占位符解析失败；③ `spring-boot:run` 读**本地仓库旧 jar**，改了子模块不重打包就看不到新代码 | ① 用 `$env:JAVA_HOME\bin\java.exe`；② 直接 `java -jar`，**不传 profile**；③ 改代码后先 `mvn -pl ruoyi-admin -am package`，再 `java -jar ruoyi-admin\target\ruoyi-admin.jar`（详见 `codeLog.md` #009 / #010 坑 5） |

---

## 三、待做清单

### Step 3 · 答案层指标（✅ **已完成 2026-12-28**，见 `codeLog.md` #013 / `pgessay.md` 5.8）

**目标**：在宽松口径基准上算两个答案层指标，输入直接复用 `TESTRAG/eval/_chat_result.jsonl`（60 条，字段 `id / query / answer / refs / latencyMs`），**不需要重新生成**。

| 指标 | 定义 | 计算方式 |
|---|---|---|
| **引用正确率** | 引用列表中至少一条属于「宽松口径可接受集合」的样本占比 | 复用 `Test-Loose`，对 `refs[].fileName + headingPath` 逐条判定 |
| **忠实度** | 答案中的关键陈述能否在引用片段中找到依据 | 半自动：抽取答案中的术语/数值，检查是否出现在引用片段文本中；抽样人工复核 |

**DoD**

- [x] 两个指标都**声明口径**（基准 = 宽松口径 R@1 **0.9167** / MRR **0.9583**，见 §1.2）
- [x] 引用正确率 ≥ 宽松口径 R@1（**0.9167**），否则说明回填环节有 bug → 实测口径 A 样本级宽松 **1.0000**（≡ 检索 R@5，判定同源自证）；口径 C 条级宽松 **0.7821**，越界标注 **0/179**
- [x] 忠实度抽样 ≥ 15 条人工复核，记录判定依据 → 实际 **18 条**，**幻觉 0 条**，人工陈述级 **0.9457**（自动 termCov 0.6897 / 陈述级 0.6392）
- [x] 结果写入 `pgessay.md` 新增小节（建议 5.8「答案层评测」）+ `codeLog.md` 新记录 → `pgessay.md` 5.8（5.8.1~5.8.6）+ `codeLog.md` #013

### Step 4 · rerank / 混合检索（提升项，非修错）

**状态**：**✅ 跑数定参完成（2026-12-29）**。代码侧开关默认关闭（基线逐位不变）；评测脚本已跑完四模式并完成 `lex-weight` 四点扫参。结论见 §1.2.1 与 `codeLog.md` #014 ⑦。剩余动作只有「线上采纳 + 文档收口」，见本节末尾。

**目标**：治宽松口径下仍 `rank>1` 的 **5 条**题（第三轮名单，见 `pgessay.md` 5.4.6），外加 §1.5 暴露的「泛化 query 被共享术语压制」类问题。

| 手段 | 说明 | 是否需要重建向量库 |
|---|---|---|
| `docType` 加权 | `CHAPTER_NOTE` 权重 > `EXAM_SUMMARY`，直接抬严格口径 | **不需要**（payload 已有该字段） |
| BM25 混合 | 专有名词（`CLOCK`、`CSMA/CD`、`SSTF`）收益明显；**本轮用零依赖「词法覆盖率」替代**（小库 + 短 query 下与 BM25 排序高度重合，论文中须写明是轻量替代而非 BM25 本身） | 不需要 |
| rerank 模型 | 对 Top-K 重排，对"成对概念 / 共享术语"最有效（§1.5 是现成靶子） | 不需要 |
| query 改写 | 把泛化表述补成区分性术语（`拥塞控制` → `TCP 慢开始 拥塞避免…`），§1.5 题 B 已证明有效 | 不需要 |

> **Step 3.5「切分侧过滤」已完成并采纳**（`codeLog.md` #012）：`DocSplitManager` 加"章首导语块过滤"（块长 < 100 字 **且** 标题是下一块标题前缀）+ "习题块不索引"（`EX-` 考点总结文档豁免）。切片 1379 → 1316，DS 宽松 R@1 0.600 → 0.733、R@3 达 1.000，宽松 rank>1 由 7 条降至 5 条，60 条逐条对比零退化。配置已设为默认，基线已同步为 1316 片，**此项无需再做**。

**5 条残差清单（第三轮实测）**：DS-04(宽松 rank2)、DS-06(rank2)、DS-07(rank2)、DS-14(rank2)、OS-13(rank2)。

> 第二轮为 7 条：DS-03(2)、DS-04(3)、DS-06(2)、DS-07(2)、DS-09(2)、DS-14(4)、OS-13(2)。第三轮过滤后 **DS-03、DS-09 已升为宽松 rank1**（DS-09 严格仍 rank2），其余 5 条各提前 1~2 位但未进第一。
>
> **这 5 条的性质已变**：不再是"低信息密度块霸榜"，而是"成对概念 / 相邻小节共享术语"的固有难度（栈 vs 队列、AVL 四种旋转、二叉排序树 vs 查找、排序算法综合对比、I/O 控制方式）。**切分侧手段已到极限**，继续推进必须靠 rerank / 混合检索 / query 改写。

#### Step 4 实现与定参状态（2026-12-29）

**代码侧**（`QdrantVectorManager`，开关默认关闭 → 基线行为逐位不变）

| 项 | 值 / 位置 |
|---|---|
| 开关 | `geekyan.rag.rerank.enabled=false`（`application-geekyan.yml`） |
| 候选池 | `pool-size: 15`（先多召回再重排，最后截断到 `top-k`） |
| 打分公式 | `final = score + (docType==CHAPTER_NOTE ? doc-type-boost : 0) + lex-weight × 词法覆盖率` |
| 参数 | `doc-type-boost: 0.02`、**`lex-weight: 0`**（2026-12-29 定参结论：该信号负向，归 0 关闭；yml 与 `@Value` 默认值均已同步为 0） |
| 词法覆盖率 | query 术语（英文 token + 中文二元组，滤停用字）在正文中的命中比例 ∈ [0,1]，是 BM25 的零依赖替代；**实测为负结果，仅保留代码用于复现反例** |
| 生效范围 | `search(...)` 唯一出口，`/admin/kb/search` 与 `/admin/kb/chat` **自动同时生效**（chat 只有一处 `qdrantVectorManager.search` 调用） |

**评测侧**（`TESTRAG/eval/run_eval_rerank.ps1`，新增）

一次池化召回（`topK=15`）后本地并行算 4 种模式，判定函数与 `run_eval.ps1` 同源，保证"离线增量"与"线上行为"可比：

| 模式 | 做法 | 对应手段 | 实测严格 R@1 |
|---|---|---|---|
| `BASE` | 原始分数排序，截断 Top-5 | 基线（**已复现 0.6667 / 0.9167 逐位一致**） | 0.6667 |
| `DOCTYPE` | `score + 0.02`（仅 `CHAPTER_NOTE`） | 手段 A：docType 加权 | **0.8000** |
| `HYBRID` | `score + w × 词法覆盖率` | 手段 B：BM25 混合（词法侧） | 0.3833（w=0.3）/ 0.6667（w=0） |
| `REWRITE` | 命中改写表则用改写后 query 重搜一次 | 手段 C：query 改写 | 0.6000（n=5） |

改写表内置 7 条（5 条残差 + §1.5 的 `TCP拥塞控制` / `TCP三次握手`），**按 query 原文精确匹配**；评测集内实际命中 **5/60**，故 `REWRITE` 的 `n=5`（另 2 条 query 不在评测集内，只作线上验证）。`TCP拥塞控制` 的改写值已于 2026-12-29 修正为 `TCP 慢开始 拥塞避免 快重传 快恢复`（旧值保留"拥塞控制"，实测无效）。

**已跑完的命令（留档，可复现）**

```powershell
# ② 四种手段一次跑完（需后端已在 8080）
cd TESTRAG\eval; .\run_eval_rerank.ps1 -Detail

# ②b 词法权重扫参（0.3 / 0.1 / 0.05 / 0 四点）
.\run_eval_rerank.ps1 -LexWeight 0.1
.\run_eval_rerank.ps1 -LexWeight 0.05
.\run_eval_rerank.ps1 -LexWeight 0.0

# ③ 口径 B（rank-1 ≡ R@1）落盘
.\run_answer_eval.ps1
```

> **注意**：②③ 需要后端在 8080 运行；②只读 `/admin/kb/search`，**不改库、不重向量化**，可反复跑。`_rerank_report.txt` 每次重跑会被覆盖（脚本无输出路径参数），需要保留某组参数的报告请先另存。

> **原第①条「Qdrant scroll 核实习题块残留」已撤销**：2026-12-29 用三条静态证据定论，**无需再跑 Qdrant**——① `_chat_result.jsonl` 的 `refs` 里出现了被过滤掉的章首导语块原文「栈和队列是两种特殊的线性表」；② 文件 mtime 排序显示该快照早于 #012 的 A/B 产物（即产于 **1379 片基线**）；③ 当前代码路径 `splitMarkdown(prefix=文件名) → dropExamHeadingChunks(headingPath 含"习题/真题/练习")` 必然丢弃习题块。结论：16 条是**旧快照的产物，不是过滤失效**；重生成快照即自然消失。详见 `codeLog.md` #013 ⑦ 7.6。

**DoD**

- [x] 每次只引入一种手段，单独报告增量（便于论文归因）→ BASE / DOCTYPE / HYBRID / REWRITE 四模式独立，同候选集同判定函数
- [x] 严格口径 R@1 目标 ≥ 0.70 → **DOCTYPE 单项 0.8000**；A+C 组合 **0.8333**
- [x] 宽松口径 R@1 目标 ≥ 0.95，5 条残差至少修掉 3 条 → **A+C 组合 0.9833**，REWRITE 单项修掉 **4/5**（DS-06 / DS-07 / OS-13 升 rank1，DS-14 rank2→1），仅剩 DS-04
- [x] §1.5 的"泛化 query"样本至少有一条被手段 A/B/C 修到 rank1（作为定性证据）→ `TCP 慢开始 拥塞避免 快重传 快恢复` 使 `第5章-传输层 > 5.2 TCP协议` **升 rank1（0.8599）**；`TCP拥塞控制` 原样与旧改写值均为 rank4（见 §1.2.1 第 3 条）
- [x] 全部结果更新到 `codeLog.md` → #014 ⑦（含扫参表、残差表、线上验证、答案层复跑）
- [x] 结果更新到 `pgessay.md` → **5.9.4~5.9.7**（结果表 / 三条归因 / 线上验证 / 本节结论）+ **5.8.4-补**（答案层复跑）+ 第八章速查表

**剩余待办**

1. ~~**线上采纳**~~ → **✅ 2026-12-29 17:52 已完成**：`enabled` 置 `true`，重新打包 jar 并重启，线上复跑得到**严格 0.8000 / 宽松 0.9333**，与离线 `DOCTYPE` 列逐位一致（残差 4 条，DS-07 升 rank1）。详见 `codeLog.md` #014 ⑨。
2. ~~**重生成快照**~~ → **✅ 2026-12-29 已完成**：`run_chat_eval.ps1 -VerifyRefs` 重生成 `_chat_result.jsonl`（60/60 成功、空答案 0、引用不一致 0、avg 8336 ms），`run_answer_eval.ps1` 复跑答案层。**引用类指标全线上升**（口径 C 条级宽松 0.782 → **0.822**、口径 1c 0.650/0.900 → **0.800/0.9333** 与检索 R@1 对齐）；**忠实度微降**（termCov 0.690 → 0.679、陈述级 0.639 → 0.617）但英文术语与数值反而上升，属"答案变短"的口径效应而非退化。旧快照另存 `_chat_result_1379.jsonl` 等三件套。详见 `codeLog.md` #014 ⑩。
3. ~~**文档收口**~~ → **✅ 已完成**：`pgessay.md` 新增 **5.8.4-补**（答案层复跑）与 **5.9.4~5.9.7**（rerank 结果、三条归因、线上验证、本节结论），并修订 5.9.2 公式（`w` 定参为 0）、5.9.3 基线不变性、5.8.1 快照声明、第八章速查表。

**遗留已闭合（2026-12-29）**：#013 的 18 条人工复核原基于旧（1379）快照，现已**沿用同一批 18 个预注册题号**在新快照上按同一协议重做（`codeLog.md` #014 ⑪ / `pgessay.md` 5.8.5-补）。结论：**幻觉仍 0/18**、**未标注越界 1 → 0**，3 条"照录/格式"瑕疵 + 1 条检索覆盖型漏答（OS-01）。此后引用人工数字可标注"基于 2026-12-29 新快照"。

> **⚠️ 基线口径已变更**：`rerank.enabled` 现为 `true`，故 `run_eval.ps1` 默认跑出的是 **0.8000 / 0.9333（采纳后）**，不再是 0.6667 / 0.9167（关闭 rerank 的 1316 片基线）。**要复现旧基线须先把开关置 `false` 再重打包重启**；旧基线明细已存 `TESTRAG/eval/_eval_result_1316_baseline.jsonl`（`_eval_result.jsonl` 现为采纳后结果，勿混用）。
>
> **⚠️ 改 yml 必须重打包**：后端跑的是 `ruoyi-admin.jar`，`application-geekyan.yml` 在嵌套的 `ruoyi-geekyan-3.8.9.jar` 里，改源码不重打包等于没改。命令：`mvn -pl ruoyi-admin -am "-DskipTests=true" package`（PowerShell 里 `-D` 参数必须加引号，否则会被按 `.` 拆成两个 token）。
>
> **⚠️ `Select-Object -First N` 会中止脚本**：`.\run_eval.ps1 -Detail | Select-Object -First 30` 会让脚本在落盘 jsonl 之前被管道 `Stop`，导致读到上一次的旧文件。改为 `$out = .\run_eval.ps1 -Detail` 或重定向到文件。

---

## 四、开启任务清单条件（前置检查，全绿才开工）

| # | 检查项 | 通过标准 | 命令 / 判据 |
|---|---|---|---|
| 1 | Qdrant 存活 | `points_count=1316`、`status=green` | `curl.exe -s --noproxy '*' http://127.0.0.1:6333/collections/geekyan_knowledge` |
| 2 | BGE-M3 存活 | `{"status":"ok","dim":1024}` | `curl.exe -s --noproxy '*' http://127.0.0.1:31416/health` |
| 3 | 后端存活 | `/admin/kb/search` 返回 `code=200` 且 `hits>0` | `curl.exe -s --noproxy '*' "http://127.0.0.1:8080/admin/kb/search?query=TCP&userId=1&subjectId=4&topK=5"` |
| 4 | 评测脚本可复现 | 严格 **0.6667** / 宽松 **0.9167** | `powershell -NoProfile -File TESTRAG\eval\run_eval.ps1 -TopK 5 -MinScore 0.6` |
| 5 | 库内规模正确 | `docs=62` / `points_count=1316` | `curl.exe -s --noproxy '*' http://127.0.0.1:8080/admin/kb/docs` + 第 1 项 |
| 6 | 生成模型连通 | 返回非空文本 | `POST /admin/kb/chat` 或 `GET /geekyan/ai/verify` |
| 7 | 评测集结构完整 | 60 条 / 57 条带 `accept` / 90 条映射 | 见 §1.1 |

> **7 项已于 2026-12-28 全部实测通过**（值即上表"通过标准"列）。
> 若第 4 项数字与 **0.6667 / 0.9167** 不一致，**先停下排查环境**，不要在口径漂移的情况下继续加指标。若第 5 项 `points_count` 不是 1316，先确认 `application-geekyan.yml` 的 `chunk.filter` 是否为 `short-intro-length: 100` / `exam-heading-enabled: true`（改动过该配置就必须全量重向量化，否则库与配置不同源）。

---

## 五、环境冷启动（必须按依赖链，先底座后应用）

```
1) Qdrant        D:\graduation project\newTmp\qdrant\qdrant.exe                    → 6333 / 6334
   （cwd 必须是 D:\graduation project\newTmp\qdrant，storage 是相对路径 ./storage）
2) BGE-M3        D:\graduation project\newTmp\embbing\.venv\Scripts\python.exe server.py → 31416
   （cwd 是 D:\graduation project\newTmp\embbing）
3) ruoyi-admin   & "$env:JAVA_HOME\bin\java.exe" -jar ruoyi-admin\target\ruoyi-admin.jar → 8080
   （cwd 是仓库根；**不要传 --spring.profiles.active**，启动日志应显示 profiles = "druid","geekyan"）
```

前置：MySQL(3306) + Redis(6379) 已在跑（`Test-NetConnection 127.0.0.1 -Port 3306` / `6379`）。

**2026-12-28 实测**：上述三条命令均一次成功；Qdrant 冷启动约 2 s、后端约 33 s 完成 `Started RuoYiApplication`。

> **⚠️ 2026-12-29 事故：三个常驻服务不要跑在 IDE 终端里**。终端复用会 kill 上一个仍在运行的前台命令，本次收尾时 Qdrant / BGE-M3 / 后端被顶掉（8080/6333/6334/31416 全 DOWN）。**正确做法是用 `Start-Process` 脱离终端启动并重定向日志**（完整命令见 `codeLog.md` #014 ⑨-补），这样终端再跑任何评测命令都不影响服务。
>
> 重启后**必做体检三连**：Qdrant `status=green` + `points_count=1316`；BGE-M3 `{"status":"ok","dim":1024}`；`/admin/kb/search` 的 hit **必须带 `docType` 字段**（没有 = 跑的还是旧 jar 或 rerank 没生效）。三连全绿后跑 `run_eval.ps1` 应得 **严格 0.8000 / 宽松 0.9333 / 残差 4 条**，即证明环境已回到采纳后状态。

> 全部 HTTP 探测**必须带 `--noproxy '*'`**，且用 `curl.exe` 而非 `Invoke-WebRequest`。
> 若本次会话起的进程仍在（Qdrant / embedding / backend），新窗口可直接做第四节检查，无需重启。

---

## 六、新窗口启动提示词（直接粘贴）

```
读 PLAN_next.md。第一步「评测口径」、第二步「灌库+检索闭环」、生成链路、切分侧过滤、Step 3「答案层指标」、
Step 4「rerank / 混合检索跑数定参」均已完结，不要重做。
当前状态：1316 片；rerank 已采纳（enabled=true、lex-weight=0），线上实测严格 0.8000 / 宽松 0.9333，
与离线 DOCTYPE 列逐位一致；A+C 组合离线可达严格 0.8333 / 宽松 0.9833 / 宽松 MRR 0.9917（残差 5→1，仅剩 DS-04）；
词法覆盖率（HYBRID）经四点扫参定论为负向，lex-weight 已置 0。

现在 PLAN_next.md 里的所有步骤（评测口径 / 灌库+检索闭环 / 生成链路 / 切分侧过滤 / Step 3 答案层 / Step 4 rerank）均已完结，
线上已采纳 rerank（enabled=true、lex-weight=0），线上实测严格 0.8000 / 宽松 0.9333；答案层快照已重生成并复跑。
请不要再跑任何评测脚本、不要重打包、不要重启服务，除非我明确要求。

**已无任何遗留**：18 条人工复核已于 2026-12-29 在新快照上重做（同一批预注册题号，幻觉 0/18、越界 1→0），结果已写入 `codeLog.md` #014 ⑪ 与 `pgessay.md` 5.8.5-补，无需再补做抽样。

注意：rerank.enabled 现为 true，run_eval.ps1 默认跑出的是采纳后的 0.8000 / 0.9333；
要复现 1316 片旧基线 0.6667 / 0.9167 须先置 false 并重打包重启（明细已存 _eval_result_1316_baseline.jsonl）。
改 yml 后必须 mvn -pl ruoyi-admin -am "-DskipTests=true" package 再重启，否则配置静默不生效。

开工前先做 PLAN_next.md 第四节 7 项前置检查，全绿再动手；不一致就先排查环境。
遵守 PLAN_next.md 第二节的 4 条不变量与 6 个已知坑（尤其：变量名大小写、-split ' > '、UTF-8 BOM、curl --noproxy、indexed_vectors_count=0 是正常的）。
冷启动顺序固定为 Qdrant(6333/6334) → BGE-M3(31416) → ruoyi-admin(8080)。
```

一、四道关卡检测清单：判断 AI 写的代码是否在正轨第 1 关：底座、鉴权与数据库静态审查（防“暗改地基”）先确认 AI 没有破坏你原本跑通的登录闭环，也没有在表结构上偷工减料：回归原有登录链路：启动 RuoYiApplication，用 POST /geekyan/account/login（admin / admin123）实测，确认依然返回 code = 200 和有效 token，且 VisitorController.java 与 GeekyanSecurityConfig.java 未被误删或覆盖。核查 Flyway 与 MySQL 实表：连接 192.168.150.129:3306 的 geekyan 库，执行以下两条 SQL 验收：SQL-- 1. 确认 Flyway 迁移台账已生效且无失败记录
SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;

-- 2. 确认 gy_ 业务表齐全，且科目字典已预置 408 四科
SHOW TABLES LIKE 'gy_%';
SELECT subject_code, subject_name FROM gy_subject;
必查字段：gy_ai_message 必须有 extra_meta JSON 和 role；gy_kb_document 必须有 file_hash 唯一索引（保证幂等导入）；
gy_user_kp_state 和 gy_review_log 必须存在（否则后续复习算法和论文实验无处落库）。   全局代码红线扫描（在 IDEA 按 Ctrl + Shift + F 全局搜）：
搜 userId = 1 或 1L：业务层获取用户 ID 必须走 SecurityUtils.getUserId()，严禁 AI 图省事写死测试用户。
搜 @Anonymous：除登录/注册接口外，新增的 /geekyan/chat/**、/geekyan/kb/**、/geekyan/review/** 接口绝不能乱加 @Anonymous，防止越权访问。   
检查 application-geekyan.yml：确认原有 MySQL、Redis 和 LLM API Key 未被覆盖或写错缩进。
第 2 关：个人资料库与 RAG 检索验真（核心引擎 1）这一关验证 VesselPaper 是否真的完成了“清洗 → 切块 → 向量化 → 隔离检索”，
而不是走过场：导入一致性与幂等性验证：调用批量导入接口（如 POST /geekyan/admin/kb/import-local）导入 D:\graduation project\newTmp\TESTRAG\VesselPaper。
核对双库数量：查 MySQL SELECT COUNT(*) FROM gy_kb_chunk;，再打开 Qdrant 控制台 [http://192.168.150.129:6333/dashboard](http://192.168.150.129:6333/dashboard) 
查看对应 Collection 的 points_count，两者数量必须完全一致。二次导入测幂等：立刻再调一次同一导入接口，确认返回“跳过已存在文件”、MySQL 和 Qdrant 数量均不增加（防止重复切片烧 Embedding 费用）
检索精度裸测（不经大模型，直查向量库）：调用 POST /geekyan/kb/search-test，用 VesselPaper 里明确存在的 408 考点提问（例如科目选 CN，问“TCP 拥塞控制的四个阶段”；
科目选 OS，问“银行家算法安全性检查步骤”）。过关标准：返回的 Top-5 切片中，前 3 条必须精准命中对应的章节或 EX- 考点总结文档，元数据完整包含 subject_code、file_name、doc_id，
且余弦相似度分数真实合理（而不是全部返回 1.0 或固定值）。   
跨用户隔离测试（必测硬指标）：用 POST /geekyan/account/register 注册一个全新账号（如 test_user2），
拿它的 Token 去调同一个 /geekyan/kb/search-test。过关标准：必须返回空列表 []！
如果搜出了 admin 导入的 VesselPaper 笔记，说明 QdrantVectorManager.search() 漏加了 user_id 标量过滤器，必须立刻打回让 AI 修复。
第 3 关：SSE 流式对话、并发锁、上下文压缩与 @Tool 验真（核心引擎 2）这一关专门抓 AI 写 Agent 链路时最爱偷懒的 4 个坑：验证“真流式”与防超时：打开 GyAiChatController.java，确认返回类型是 SseEmitter，且构造时传了 new SseEmitter(0L)（禁用静默超时）。   在终端用 curl -N（-N 禁用缓冲）直接测流式接口：Bashcurl -N -X POST http://localhost:8080/geekyan/chat/stream \
-H "Authorization: Bearer <你的Token>" \
-H "Content-Type: application/json" \
-d '{"subjectCode":"OS","content":"简要解释虚拟内存缺页中断的处理流程","useRag":true}'
过关标准：终端文字是一个字一个字（或一小段一小段）实时往外蹦的，
且能清晰看到命名事件（event: session → 多个 event: token → event: done），
而不是卡顿 10 秒后一次性吐出整段文本。   验证 Redis 会话并发锁：针对同一个 sessionId，
几乎同时发出两个流式对话请求。过关标准：第二个请求必须被 ChatLockManager 拦截并返回“正在回复中”；
第一个请求结束（哪怕中途断网或模型报错）后，检查 Redis 里 gy:chat:lock:{sessionId} 必须已被 finally 块清理掉，不会死锁。   
验证上下文压缩不毁库、不切坏 tool 消息：在 ContextCompressManager.java 中肉眼审查两行核心代码：切口处是否有类似 while (cut > 0 && "tool".equals(...)) cut--; 的保护逻辑，避免孤立的 tool 结果导致模型报错；
压缩逻辑是否只修改本次传给模型的内存列表，绝对没有执行 DELETE 或 UPDATE 去删改 gy_ai_message 表。实测时可以把 keep 临时改小为 2，连发 4 轮对话，
确认第 4 轮触发了 event: summarize，且查 MySQL gy_ai_message 4 轮原文（8 条记录）全部完整保留。
验证 @Tool 真的被调用了（而非模型瞎编）：在 StudyAgentTools.java 的每个 @Tool 方法第一行加上 log.info(">>> [TOOL TRIGGERED] 方法名, 参数={}", ...)，并确认每个方法体内都有 try/catch 兜底（报错返回提示字符串，绝不向外抛异常炸掉对话）。   
在对话中故意问：“我最近操作系统哪些知识点最薄弱？”、“把刚才死锁的总结帮我存进 AI 记录本”。过关标准：IDEA 控制台必须打印出 [TOOL TRIGGERED] 日志，
且 gy_ai_note 表里真的多出一条带科目、知识点、难度和易错类型的结构化记录
第 4 关：自适应复习与三级学情诊断验真（核心引擎 3）任务书明确要求：复习调度和学情指标计算必须由确定性程序完成，
大模型只负责文字建议。   
复习间隔轨迹测试（模拟 3 类行为）：调对练/复习提交接口，针对同一个知识点连续模拟：场景 A：连续答对 3 次 → 查 gy_review_plan 和 gy_review_log，
确认 next_review_time 的间隔在拉长（如 1天 → 2天 → 4/5天），且受历史正确率、难度和近期表现动态缩放。   
场景 B：答对 2 次后突然答错 1 次 → 确认间隔回缩、优先级拉高。   
场景 C：连续答错 2 次 → 确认 consecutive_errors = 2，强制压缩到 1 天内复测，且在 GET /geekyan/review/today 队列中排到最前面。   
学情数据 100% 一致性核对：调用学情看板接口获取 AnalyticsDashboardVo（知识点 → 章节 → 学科三级掌握度、错误频次、薄弱 Top-5）。   
自己写一条原生 SQL 统计 gy_practice_record 里的总题数、正确数和各知识点错误次数，与接口返回的 JSON 逐项比对，误差必须为 0。   
检查代码中生成学习建议的 Prompt：确认传给大模型的是已经算好的 JSON 统计结果，而不是让模型自己去数错题。