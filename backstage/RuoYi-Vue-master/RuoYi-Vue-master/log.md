# 问题排查与修复笔录

> **状态说明（2026-12-25 追加）**：本文件是**早期排障流水（历史记录，保持原样不改写）**，其中的切片数（1756 / 平均 314 字）、检索指标（严格 R@1 0.650、宽松 R@1 0.900）等数字反映的是**当时**的库内状态，已不是当前基线。
>
> **当前基线以 [`codeLog.md`](codeLog.md) 与 [`pgessay.md`](pgessay.md) 5.4.5 为准**：62 篇 / **1379 片** / 平均 **389** 字 / 纯标题片 0；严格 `R@1=0.650, R@3=0.900, R@5=0.967, MRR=0.7753`，宽松 `R@1=0.883, R@3=0.983, R@5=1.000, MRR=0.9347`。

## 2026-12-18 17:44

### 一、现象

1. IntelliJ IDEA 中 `ruoyi-admin/pom.xml` 报 **141 个错误**，全是 `Unresolved dependency`，例如：
   - `org.springframework.boot:spring-boot-devtools`
   - `io.springfox:springfox-boot-starter:jar:3.0.0`
   - `io.swagger:swagger-models:jar:1.6.2`
   - `com.mysql:mysql-connector-j:jar:8.0.33`
   - `com.ruoyi:ruoyi-framework:jar:3.8.9` 等内部模块
2. 项目运行不起来。

---

### 二、排查过程

1. 命令行执行 `mvn -v`，确认 Maven 3.9.11、JDK 17（`C:\Users\su\.jdks\.jdk-17`）。
2. 命令行执行 `mvn -U dependency:resolve -pl ruoyi-admin -am`，结果 **BUILD SUCCESS**，所有依赖都能正常解析下载 → 说明 pom 文件与网络均正常，IDEA 的"依赖加载不过来"是**假报错**，根因是 IDEA 的 Maven 配置与命令行不一致。
3. 检查 `D:\Maven\apache-maven-3.9.11-bin\apache-maven-3.9.11\conf\settings.xml`：
   - 本地仓库：`D:\Maven\apache-maven-3.9.11-bin\apache-maven-3.9.11\mvn_repo`
   - 镜像：阿里云（`http://maven.aliyun.com/nexus/content/groups/public/`，注意是 `http://`）
4. 执行 `mvn clean compile -DskipTests`，8 个模块全部 **BUILD SUCCESS** → 代码编译无问题。
5. 直接 `java -jar ruoyi-admin\target\ruoyi-admin.jar` 启动，报错：
   ```
   UnsupportedClassVersionError: ... compiled by a more recent version of the Java Runtime (class file version 55.0),
   this version only recognizes class file versions up to 52.0
   ```
   - `55.0` = Java 11，`52.0` = Java 8。
   - 系统 `PATH` 中 JDK 8（`C:\Users\su\.jdks\.jdk-8\bin\java.exe`）排在最前，默认 `java` 命令用的是 Java 8，版本不够。
6. 用 JDK 17 启动（`C:\Users\su\.jdks\.jdk-17\bin\java.exe -jar ...`），Spring 启动报错：
   ```
   ConflictingBeanDefinitionException: Annotation-specified bean name 'threadPoolConfig'
   for bean class [com.geekyan.config.ThreadPoolConfig] conflicts with existing,
   non-compatible bean definition of same name and class [com.ruoyi.framework.config.ThreadPoolConfig]
   ```
   → 这是**真正阻止启动的代码 Bug**。

---

### 三、根因分析

主启动类 `ruoyi-admin/src/main/java/com/ruoyi/RuoYiApplication.java` 同时扫描了两个包：

```java
@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class },
        scanBasePackages = { "com.ruoyi", "com.geekyan" })
```

于是若依原框架的 `com.ruoyi.framework.config.ThreadPoolConfig` 与 geekyan 模块新增的 `com.geekyan.config.ThreadPoolConfig` **类名相同**。两个类都标注了 `@Configuration` 但都没指定 bean 名称，Spring 默认用"类名首字母小写"作为 bean 名，两个都叫 `threadPoolConfig`，产生 `ConflictingBeanDefinitionException`，导致上下文初始化失败、应用无法启动。

> 经全项目 grep 确认：没有任何代码按名称 `threadPoolConfig` 注入该配置类本身，只注入其产出的具体 bean（`geekyanExecutor` / `threadPoolTaskExecutor` / `scheduledExecutorService`），因此给配置类改一个显式 bean 名是安全的。

---

### 四、修复内容（代码改动）

**文件**：`ruoyi-geekyan/src/main/java/com/geekyan/config/ThreadPoolConfig.java`

**原来**（第 14-16 行）：
```java
@EnableAsync
@Configuration
public class ThreadPoolConfig {
```

**现在**（第 14-16 行）：
```java
@EnableAsync
@Configuration("geekyanThreadPoolConfig")
public class ThreadPoolConfig {
```

**改动说明**：
- 加了什么：给 `@Configuration` 注解传入显式 bean 名 `"geekyanThreadPoolConfig"`。
- 减了什么：无。
- 目的：避开与若依原框架 `com.ruoyi.framework.config.ThreadPoolConfig` 默认 bean 名 `threadPoolConfig` 的冲突，让两个配置类各自独立注册，互不影响。
- 未改动框架原有代码，属于最小、局部、低风险改动。

---

### 五、验证结果

1. 修改后执行 `mvn package -DskipTests -pl ruoyi-admin -am`，8 个模块 **BUILD SUCCESS**。
2. 用 JDK 17 启动 `ruoyi-admin.jar`，bean 冲突错误消失，日志正常打印 **"若依启动成功"** banner，应用成功启动。

---

### 六、遗留 / 环境注意事项（非代码 Bug，但需关注）

#### 1. IDEA 依赖报红（141 个 Unresolved dependency）
是 IDEA 的 Maven 配置与命令行不一致导致。在 IDEA 中设置：
- `File → Settings → Build, Execution, Deployment → Build Tools → Maven`
- **Maven home path**：`D:\Maven\apache-maven-3.9.11-bin\apache-maven-3.9.11`
- **User settings file**：Override → `D:\Maven\...\conf\settings.xml`
- **Local repository**：Override → `D:\Maven\...\mvn_repo`
- 点 Maven 面板的 **Reload All Maven Projects** 刷新。

> 建议：把 `settings.xml` 里阿里云镜像的 `http://maven.aliyun.com/...` 改为 `https://maven.aliyun.com/...`。Maven 3.8.1+ 默认拦截非 HTTPS 仓库，本次能下载成功是因为 pom 里还有个 https 的 `public` 仓库兜底。

#### 2. 必须用 JDK 17 运行
`ruoyi-geekyan/pom.xml` 的 `maven-compiler-plugin` 单独指定了：
```xml
<source>17</source>
<target>17</target>
```
该模块用 Java 17 字节码编译，所以**整个应用必须用 JDK 17+ 运行**，不能用 JDK 8 / 11。
- 命令行：`C:\Users\su\.jdks\.jdk-17\bin\java.exe -jar ruoyi-admin\target\ruoyi-admin.jar`
- IDEA：`Project Structure → Project SDK` 设为 17；`Run → Edit Configurations` 里 JRE 选 17。

#### 3. 大模型连通性报错（不影响启动）
启动时日志出现：
```
[LangChain4j] 大模型连通性验证失败（不影响应用启动）: Insufficient Balance
```
原因：`application-geekyan.yml` 中 `geekyan.ai.verify-on-startup: true`，启动时自动调用一次大模型 API，但 API key 余额不足。日志已说明"不影响应用启动"，应用确实正常起来了。
- 想消除报错：把 `verify-on-startup` 改为 `false`。
- 想正常用 AI 功能：需给对应 API key 充值。

---

## 2026-12-22 晚间 — RAG 链路首次联调：4 个卡点

> 背景：本日白天已完成 V2 种子数据落账与科目读取接口（见 codeLog #002）。晚间开始搭 RAG 入库闭环（codeLog #003），首次把 62 篇语料灌进 MySQL + Qdrant。以下按"现象 → 排查 → 根因 → 处理"记录。

### 卡点 1：应用启动即失败 —— class file version 55.0

**现象**

```
java -jar ruoyi-admin\target\ruoyi-admin.jar
→ UnsupportedClassVersionError:
  com/ruoyi/RuoYiApplication has been compiled by a more recent version of the
  Java Runtime (class file version 55.0), this version only recognizes
  class file versions up to 52.0
```

**排查**

1. `55.0` 对应 Java 11，`52.0` 对应 Java 8 → 运行用的 JDK 版本低于编译版本。
2. 查 `PATH`：`C:\Users\su\.jdks\.jdk-8\bin\java.exe` 排在最前，命令行 `java` 默认走 JDK 8。
3. 查 `ruoyi-geekyan/pom.xml`：`maven-compiler-plugin` 单独指定 `<source>17</source><target>17</target>`，而父 pom 其它模块是 8。

**根因**：**多模块编译目标不一致**。`ruoyi-geekyan` 用 17 编译，`ruoyi-admin` 依赖它，所以整个产物必须是 17+ 才能运行；但系统默认 `java` 是 8。

**处理**

- 固定用 `C:\Users\su\.jdks\.jdk-17\bin\java.exe -jar ...` 启动；
- 后续所有命令（`mvn`、`java`、`jshell`）统一显式指定 JDK 17 路径，不再依赖 `PATH`。

**教训**：`mvn` 能编译成功 ≠ `java` 能跑起来。编译链与运行链要各自确认版本。

---

### 卡点 2：新增 Controller 后接口全 404

**现象**：`GyAdminKbController` 写完后 `mvn spring-boot:run` 启动，`GET /admin/kb/docs` 返回 404，日志里也没有该 Controller 的映射注册记录。

**排查**

1. 检查 `scanBasePackages = { "com.ruoyi", "com.geekyan" }` —— 包路径在扫描范围内，不是扫描漏包。
2. 检查类上有 `@RestController` + `@RequestMapping("/admin/kb")` —— 注解齐全。
3. 反编译运行中的 class 来源，发现 `spring-boot:run` 加载的是**本地 Maven 仓库里的 `ruoyi-geekyan-3.8.9.jar`**，而不是当前源码目录的 `target/classes`。

**根因**：`spring-boot:run` 解析的是已安装到本地仓库的依赖 jar，源码改动没有 `install` 就不会生效。

**处理**

```powershell
mvn -o -q -DskipTests install        # 先装进本地仓库
mvn -o -q -pl ruoyi-admin -am spring-boot:run
```

并用 `ZipFile` 读 `ruoyi-geekyan-3.8.9.jar` 条目，确认 `GyAdminKbController.class` 确实在包里。

**教训**：改子模块代码后，`spring-boot:run` 前必须 `install`；否则看到的是旧代码，且表现为"注解没生效"这种极具误导性的现象。

---

### 卡点 3：导入一启动就失败 —— 依赖服务没起

**现象**：`POST /admin/kb/import-dir` 返回 `{"msg":"导入任务已启动"}`，但进度里 `failed` 快速上涨，`lastError` 形如：

```
Connection refused: /127.0.0.1:31416
```

**排查**

1. `127.0.0.1:31416` = 本地 BGE-M3 向量服务（`D:\graduation project\newTmp\embbing\server.py`）。
2. 另需 `127.0.0.1:6333/6334` = Qdrant（`D:\graduation project\newTmp\qdrant\qdrant.exe`）。
3. 当时只起了 Spring Boot，两个依赖服务都没起。

**根因**：**三个进程的启动顺序没有约定**。RAG 链路是 Spring Boot 依赖外部向量服务与向量库，不是自包含的。

**处理**：固定启动顺序并写入操作手册：

```
1) qdrant.exe            → 6333 / 6334
2) .venv\Scripts\python.exe server.py → 31416（健康检查 GET /health）
3) java -jar ruoyi-admin.jar          → 8080
```

**教训**：分布式依赖要"先底座、后应用"；健康检查要在导入前跑一次，而不是等导入失败再回头查。

---

### 卡点 4：导入中途被打断，进度丢失且库内半截

**现象**：导入进行到一半（done=29/62），终端被新命令占用 / 会话中断，Spring Boot 进程随之退出。重启后 `import-progress` 归零（`AtomicInteger` 是进程内状态），但 MySQL 里已有 29 篇文档及其切片，Qdrant 里也有对应向量。

**排查**

1. 进度是 `AtomicInteger` 静态字段 → **进程重启即清零**，这是设计上的已知限制（单机实验用）。
2. 半截数据不会自动回滚：`uploadDocument` 是逐篇提交的，没有全局事务。

**根因**：**异步导入 + 进程内进度 + 逐篇提交**三者组合，导致"中断"这件事没有幂等恢复机制。

**处理**

1. 短期：导入期间**不占用该终端**，用轮询 `import-progress` 的方式等待；中断后直接清库重导（比"续传"更省事也更干净）。
2. 清库固定三步：

```sql
SET FOREIGN_KEY_CHECKS=0;
TRUNCATE TABLE gy_kb_chunk;
TRUNCATE TABLE gy_kb_document;
SET FOREIGN_KEY_CHECKS=1;
```

```
DELETE http://127.0.0.1:6333/collections/geekyan_knowledge
```

3. 依赖 `sha256(cleaned)` 去重：同一文件重复上传不会产生重复文档（这也是重导前必须先清库的原因，否则会被判为"已存在"）。

**教训**：实验期"全量重导"必须配套"清库 + 删集合"，否则去重逻辑会把新切片挡在门外。

---

## 2026-12-23 — 检索基线三个 Bug + 一个评测口径问题

> 背景：12-22 首版切分的小片比例过高（约 1780 片中不足 200 字占 47%），且用 `LRU` 这种必中 query 检索时 top1 落在 `6.3` 而不是 `6.3.2`。本日目标是"先修真实问题、再建评测集"，过程中连续踩了三个坑。

### Bug 1（假 Bug，先排除）：评测脚本判定全 0

**现象**：60 条评测集第一次跑完，`Recall@1 = 0 / Recall@3 = 0 / Recall@5 = 0 / MRR = 0`，即**一条都没命中**。但人工抽查 `LRU` query 明明命中了 `6.3.2`。

**排查**

1. 打印单条 query 的 `hits`，`headingPath` 形如 `第6章-虚拟存储器 > 第6章 虚拟存储器 > 6.3 页面置换算法 > 6.3.2 最近最久未使用...`。
2. 判定逻辑是 `foreach($s in $h.headingPath.Split(' > '))`，用 `6.3` 去 `-match` 每一段。
3. 实测把切分结果打印出来：切出来的是 `6`、`.`、`3`、` `、`页`、`面`……——**按单个字符切了**。

**根因**：PowerShell 的 `String.Split()` 接受的是 `char[]` 或 `string[]`。传入字符串 `' > '` 时，PowerShell 会把它**隐式转换成 `char[]`**，于是按空格、`>`、空格三个字符分别切分。这不是"分隔符匹配失败"，而是"分隔符被拆成了三个单字符分隔符"。

**处理**

```powershell
# 错误
$h.headingPath.Split(' > ')

# 正确（正则切分，按完整字符串）
$h.headingPath -split ' > '
```

改完后同一批数据立刻恢复正常。

**教训**：在 PowerShell 里对字符串做"按子串切分"，一律用 `-split`（正则），不要用 `.Split()`。`.Split()` 只适合单字符或字符集。

---

### Bug 2（真 Bug）：清洗正则吞掉整节教材 —— "S4 语料缺口"的真相

**现象**

- 用 `LRU 最近最久未使用页面置换算法` 检索，`6.3.2` 小节查不到，只能查到 `6.3 页面置换算法` 的父节内容；
- 起初判断为「**语料缺口**」：怀疑教材原文没写 LRU 小节。

**排查**

1. 先排除"语料真的缺"：直接 `grep` 原始 Markdown，`DS/第3章-树和二叉树.md` 里 `## 3.3 二叉树的遍历（核心重点！）` **明明存在**。
2. 但库内该文件的切片里，`3.3` 完全不出现。
3. 于是逐段比对「原始文本」与「清洗后文本」的字符数与内容，发现 `第3章-树和二叉树.md`：

| 阶段 | 字符数 |
|---|---|
| 原始 | 7442 |
| 清洗后 | **6748** |
| 差额 | 694 |

4. 定位差额来源：一段**连续 660 字**被整体删除，起点是 `<右子树，用于查找`，终点是 `PreOrder(T->`。
5. 阅读 [MarkdownCleanUtil.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/util/MarkdownCleanUtil.java) 发现 HTML 标签正则是：

```java
text = text.replaceAll("<[^>]+>", "");
```

**根因**：这条正则用"`<` 开头、`>` 结尾"来识别 HTML 标签。而教材正文里有大量数学/伪代码符号：

- `左子树 < 右子树` 里的 `<`
- C 代码 `T->lchild`、`T->rchild` 里的 `>`

两者被正则配成了一对"标签"，`[^>]+` 会贪婪吞掉中间**所有不含 `>` 的字符**，直到撞上下一个 `>`。于是从那个 `<` 一直到 `T->` 的 `>` 之间整整 660 字全部消失——**其中正好包含 `## 3.3 二叉树的遍历` 这一整节**。

也就是说：

> **语料并不缺。是清洗器把整节删掉了。**「S4 语料缺口」是一个被错误归因的真 Bug。

**处理**：把正则收紧为"只匹配真实标签，且内部禁止再出现尖括号"：

```java
text = text.replaceAll("<[a-zA-Z/!][^<>]*>", "");
```

- `<` 后必须紧跟字母、`/` 或 `!` → 只认 `<br>`、`</div>`、`<!-- -->` 这类真标签；
- 标签体内 `[^<>]*` 禁止出现 `<` 或 `>` → **结构上不可能跨行/跨段吞噬**。

**验证**：修复后离线校验 62 个文件，每个 `##` 小节标题都能在某个切片的 `headingPath` 里出现，**丢失小节标题数 = 0**（修复前 = 125）。

**教训**：**"清洗"是最容易被当成无害预处理的一步，但它直接决定语料完整性**。凡是"检索查不到"的现象，第一步就该做"原始文本 vs 入库文本"的字符级比对，而不是先怀疑语料。

---

### Bug 3（真 Bug）：小片合并跨小节，标题被"上提"丢失

**现象**：修完 Bug 2 后，`##` 小节标题全部回来了，但抽查库内切片发现 `DS/第3章` 的 `3.3`、`3.4`、`3.5` 三个小节标题**依然不在 `headingPath` 里**；该文件在库内只有 14 片，而离线按规则应切成更多片。

**排查**

1. 第一轮改造时，为了让"跨小节切片数 = 0"，加了两条规则：
   - 标题一变立即 flush（这条没问题）；
   - 小片合并用 `deepestCommonPath(last, chunk)` 求最深公共祖先，并把合并后标题**上提**为该公共祖先。
2. 打印合并过程，发现链式合并：`3.2 特殊二叉树` 的末片很小 → 与 `3.3` 首片合并 → 标题上提为公共父节 `3.2 特殊二叉树` → 该片变大但仍可能不足上限 → 继续把 `3.4` 首片也吸进来 → 一路到 `3.5`。
3. 结果：`3.3/3.4/3.5` 的全部内容都挂在 `3.2 特殊二叉树` 名下，**标题与内容自相矛盾**。

**根因**：`deepestCommonPath != null` 这个条件太松——只要两片有 ≥2 段公共前缀就允许合并。而"有公共父节"几乎恒成立，等于**没有任何约束**。更根本的是：**合并后修改 `headingPath` 这个动作本身就是错的**，它让"标题"不再是"内容的真实出处"。

**处理**：删除 `deepestCommonPath`，合并条件收紧为"**`headingPath` 完全相等**"，且**合并后不改标题**：

```java
boolean tiny        = chunk.getContent().length() < RagConstants.CHUNK_MIN_SEGMENT;
boolean fits        = last.getContent().length() + 2 + chunk.getContent().length() <= maxSegment;
boolean sameHeading = last.getHeadingPath().equals(chunk.getHeadingPath());
if (tiny && fits && sameHeading) {
    String combined = last.getContent() + "\n\n" + chunk.getContent();
    last.setContent(combined);
    last.setCharLength(combined.length());
    continue;                       // headingPath 原样保留，不上提
}
```

**为什么这样是对的**：合并只会发生在"同一小节被 800 字上限切开的相邻两片"，此时两片标题**天然相同**；标题不同就说明已经跨节，**一律不合并**。于是"跨小节切片 = 0"从"事后统计"变成了**结构性保证**。

**验证**（离线不变量校验，62 文件全量）

| 版本 | 切片数 | 平均长度 | 超 800 字 | 丢失小节标题 |
|---|---|---|---|---|
| 清洗修复前 | 1201 | 460 | 0 | 125 |
| 清洗修复 + 合并收紧 | 1756 | 314 | 0 | **0** |

库内实测 `docs=62 / chunks=1756 / avg_len=314`，与离线计算**逐位吻合**。

**教训**：合并/重写元数据这类"看起来在优化"的操作，必须先明确一条不变量（这里是"`heading_path` 必须与内容真实出处一致"），再用它反向约束算法。用"公共祖先"这种模糊关系做约束，等价于没约束。

---

### 问题 4（不是 Bug，是评测口径）：CN-07 / CN-09 未命中

**现象**：修复后 60 条评测中仍有 2 条完全未命中（Recall@5 内都找不到）：

| id | query | 标注答案 |
|---|---|---|
| CN-07 | 路由表的结构和分组转发 | `第4章-网络层.md #4.3 IP路由` |
| CN-09 | TCP三次握手的过程 | `第5章-传输层.md #5.2 TCP协议` |

**排查**

1. 先确认标准答案切片**在库里是否存在**：

```
第4章-网络层.md  chunk_index=3  char_length=210  heading_path=第4章-网络层 > 第4章-网络层 > 4.3 IP路由
第5章-传输层.md  chunk_index=2  char_length=593  heading_path=第5章-传输层 > 第5章-传输层 > 5.2 TCP协议
```

→ **存在**，说明不是切分丢片。

2. 再看实际召回 top5：

```
CN-07:
 1. 0.8624 | EX-第四章总结.md | ... > 子网与超网 > 网络层转发分组流程 | "路由表包括：1.目的网络地址 2.目的网络子网掩码..."
 2. 0.8514 | EX-第四章总结.md | ... > 网络层设备（路由器）
 3. 0.8488 | EX-第四章总结.md | ... > 网络层设备（路由器）
 4. 0.8453 | EX-第四章总结.md | ... > 网络层基本概念 > 路由选择与分组转发
 5. 0.8446 | EX-第四章总结.md | ... > 路由算法与协议

CN-09:
 1. 0.8592 | EX-第五章总结.md | ... > ※※※TCP协议 > 建立连接：TCP三次握手/三报文握手
 2. 0.8330 | EX-第五章总结.md | 同上
 3. 0.8172 | EX-第五章总结.md | ... > 连接释放：TCP四次挥手/四报文挥手
 ...
```

**根因**：语料里**同一知识点存在两份**——一份在教材正文（`第4章-网络层.md`），一份在考点总结（`EX-第四章总结.md`）。考点总结本身就是浓缩版讲解，语义密度更高，向量相似度反而更高。而评测集只标注了**教材正文那一份**，于是"命中了语义等价的另一份"被判为失败。

**结论**：这**不是召回失败，是评测口径问题（ground truth 唯一性过强）**。同样的原因也解释了另外 19 条 `rank>1`：同章相邻小节、正文与总结互相竞争。

**处理（待办，不属本轮）**

1. 评测集升级为**多答案标注**：一条 query 允许给出多个可接受出处（如 `第4章-网络层.md#4.3` 或 `EX-第四章总结.md` 中的对应小节），命中任意一个即算成功；
2. 或在论文中**分开报告两组指标**：严格口径（只认教材正文）与宽松口径（允许等价来源），并说明差异来源；
3. 若要真正拉开排名，需要引入 rerank 或标题加权（正文与总结的 `docType` 已在 payload 里，可直接用于加权）。

**教训**：**评测集的标注口径必须与语料的实际结构匹配**。语料有重复来源时，"唯一标准答案"会把正确行为判成错误——这比指标偏低更危险，因为它会误导后续优化方向。

---

### 本轮遗留待办

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 评测集支持多源等价答案 | 消除 CN-07 / CN-09 这类"正确却被判错"的样本 |
| P1 | 兄弟小节竞争（19 条 rank>1） | 需 rerank、标题加权或 `docType` 加权 |
| P1 | 小片仍占 47.9%（841/1756） | 可在不跨小节前提下提高 `CHUNK_MIN_SEGMENT`，或允许"同父节兄弟"合并 |
| P2 | 纯向量检索 | 无 BM25/关键词混合，专有名词长尾易失手 |
| P2 | 导入进度进程内保存 | 重启即清零，后续可落库 |

---

## 2026-12-24 — 把"评测口径问题"真正修掉：多源等价答案 + 双口径

> 背景：12-23 的遗留 P0 是"CN-07 / CN-09 被误判"。本轮不动检索链路、不动切片、不重建向量库，**只改评测集与评测脚本**，目标是把"正确却被判错"从指标里剥离出来。

### 做了什么

1. **评测集升级**：60 条样本各加 `accept` 数组（`{file, heading, headingPath}`），即"多源等价答案"。57 条找到等价出处（共 90 条映射），3 条（DS-15 / CN-14 / CN-15）在 `EX-*` 总结里确实没有对应内容，其宽松口径等于严格口径。
2. **等价答案由脚本生成**（`eval/_gen_accept.ps1`）：遍历全部 `EX-*.md`，按 `#` 层级维护标题路径栈 → 用查询主题关键词在标题文本上匹配 → 只保留"路径前缀精确相等"的结果 → 排除「数据结构及其操作总结」子树（那是代码实现，不是知识点讲解）→ 归一化 `$`、`※`、空白后去重。生成后人工复核。
3. **评测脚本改为双口径判定**（`eval/run_eval.ps1`）：`Test-Strict`（仅教材正文）与 `Test-Loose`（严格 ∪ 等价出处），同一批检索结果跑两遍判定，输出总指标 + 分科指标 + 未命中清单 + 救回/提前清单，并把明细落盘到 `eval/_eval_result.jsonl`。

### 结果

| 口径 | R@1 | R@3 | R@5 | MRR | 完全未命中 |
|---|---|---|---|---|---|
| 严格（仅教材正文） | 0.650 | 0.900 | 0.967 | 0.779 | 2 / 60 |
| 宽松（含等价来源） | **0.900** | **1.000** | **1.000** | **0.944** | **0 / 60** |

- **严格口径与 12-23 完全一致**（0.650 / 0.900 / 0.967 / 0.779）→ 证明升级没有偷偷"放宽判定"，只是补上了等价答案；
- CN-07 / CN-09 在宽松口径下均为 **rank=1**，假阴性消除；
- 另有 **13 条**被等价来源从严格 rank>1 提前到 rank=1（CO-03/12/13/15、OS-03/04/05/06/14、CN-03/06/12/13），所以 R@1 的 0.65 → 0.90 不只来自"救回 2 条"。

### 踩坑：PowerShell 变量名大小写不敏感（这次真的卡了很久）

**现象**：加完双口径判定后，脚本跑出来**所有指标全 0**。调试打印显示 `$hits` 在循环开始前还是 `Object[]`、`Count=5`，进了循环就变成 `String`、`Count=1`。

**排查过程**：一路加 `[DBG]` 打印，最后用 `type=$($hits.GetType().Name)` 二分定位到：`$hits` 在"取数组之后、进入判定循环之前"就已经被改成了字符串，而那段代码里唯一的新增语句是 `$hitS = ''`。

**根因**：

```powershell
$hits = @($resp.data.hits)   # 命中数组
$hitS = ''                   # 想记录严格命中的出处 —— 但 $hitS 与 $hits 是同一个变量！
```

**PowerShell 变量名不区分大小写**，`$hitS` 和 `$hits` 只差一个字母大小写，指向同一个变量。于是 `$hitS = ''` 把命中数组清空成空字符串，后面 `$hits[$k]` 全部取空，判定恒为 `False`，指标自然全 0。

**处理**：重命名为 `$traceS` / `$traceL`，与 `$hits` 彻底区分。

**教训**：这已经是 PowerShell 在这套评测脚本上坑的第二次了（12-23 是 `String.Split(' > ')` 被当成 `char[]` 逐字符切分）。两次都不是"逻辑写错"，而是**语言隐式行为**。因此定一条规矩：

> 评测脚本里的变量名**不允许存在大小写变体**（如 `$hits` / `$hitS` / `$Hits`）；对字符串按子串切分一律用 `-split`，不用 `.Split()`。

### 新的遗留

| 优先级 | 事项 | 说明 |
|---|---|---|
| P1 | 宽松口径仍有 6 条 rank>1 | 全是"成对概念"题（栈/队列、邻接矩阵/邻接表、DFS/BFS、曼彻斯特/差分曼彻斯特），纯向量无法区分"问的是哪一个" |
| P1 | 等价答案个别映射偏宽 | 如 CO-13「指令流水线的数据冒险」映射到「流水线概述」，语义相关但不够精确，已如实记录未强行剔除 |
| P2 | 等价答案依赖手工关键词表 | 换语料需重跑脚本 + 人工复核，结论不可直接复用 |
| P2 | 对照组未按双口径重测 | 对照组切片已不在库中；论文中注明"对照组 = 原口径（严格）"，与实验组严格列同口径可比 |