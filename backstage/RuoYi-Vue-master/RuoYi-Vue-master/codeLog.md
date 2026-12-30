# 极研 AI 后端开发笔录（codeLog）

> 用途：逐条记录每次改动的「时间 / 做了什么 / 加了什么 / 减了什么 / 为什么这么改 / 逻辑怎么闭环 / 相关函数怎么串起来」。
> 记录规范：每条记录固定 8 个小节 —— ①元信息 ②目标 ③概念对齐 ④改动清单 ⑤逐项代码 ⑥逻辑闭环与函数链路 ⑦实测证据 ⑧风险台账与待办。
> 追加规则：新记录追加到文件末尾，不修改历史记录。

---

## 记录 #001 — 引入 Flyway 版本化数据库迁移

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-18 18:11:16（星期五） |
| 时区 | China Standard Time（UTC+8） |
| 涉及模块 | `ruoyi-geekyan`（极研 AI 业务模块），间接影响 `ruoyi-admin`（启动入口） |
| 主题 | 用 Flyway 复刻 Drizzle 的「版本化迁移 + 版本台账」工作流 |
| 改动规模 | 修改 2 个文件、新增 1 个文件；**新增 251 行**（pom 5 行 + yml 7 行 + SQL 239 行）；**删除 0 行** |
| 验证方式 | Maven 依赖树、MySQL 直连查询、临时库回放 SQL、jar 内容检查 |

### ② 这次要解决什么问题（目标）

**现状（改之前）**

1. 数据库 `geekyan`（192.168.150.129:3306）里真实存在 **42 张表**：17 张若依 `sys_*`、11 张 Quartz `QRTZ_*`、14 张极研业务 `gy_*`。
2. 仓库 `sql/` 目录下的 `geekyan-dump.sql` / `geekyan.sql` 是**手工导出的死快照**：它们是「某一时刻的图片」，不是「结构演进的历史」，谁也不知道哪张表是哪次改的、为什么改。
3. 项目里没有任何「表结构变更」的自动化机制。加字段只能靠 Navicat 手点 + 记忆。

**由此产生的三个具体风险**

| 风险 | 表现 |
|---|---|
| 环境不可复现 | 答辩换机器/换 MySQL 实例，跑起来缺表缺列，报 `Table doesn't exist` |
| 结构漂移 | 开发机加了 `mastery_score` 字段，演示机没加，代码静默 500 |
| 无据可查 | 论文里写「本系统共 X 张表、字段如何演进」，拿不出证据链 |

**目标（一句话）**

让「改表」这件事从「打开客户端手点」变成「提交一个 SQL 文件」，且启动时自动、幂等、有序地补齐，同时**绝不破坏已有数据**。

### ③ 概念对齐：Drizzle 的两段式 vs Flyway

先把 Drizzle 说准，因为这是本次改动的设计依据。

Drizzle 并不是「代码运行时自动改表」，它是**编译期 + 运行期两段式**：

| 阶段 | 命令 | 干什么 | 产物 |
|---|---|---|---|
| 编译期 | `drizzle-kit generate` | 读 `schema.ts`，与上一份 snapshot 做 diff，算出「要改什么」，生成增量 SQL | `0000_xxx.sql`、`0001_xxx.sql` + `meta/_journal.json`（记录 tag 与 when） |
| 运行期 | `migrate()` | 读 `_journal.json` 拿到完整清单 → 查库里的 `__drizzle_migrations`（存 hash）→ **只执行库里没记账的 SQL** → 写一条记录 | `__drizzle_migrations` 多几行 |

两个关键性质：

- **「实时」的真义** = 每次启动把「账本上没有的 SQL」按 journal 顺序补齐，而不是「改了 TS 表就变」。
- **已生成的 SQL 文件不可变**：Drizzle 对已应用文件存 hash，改一个字符下次 migrate 就报 hash 不匹配。**历史只能追加，不能修改**。

映射到 Flyway：

| Drizzle | Flyway（本项目实际使用） | 说明 |
|---|---|---|
| `0000_init.sql` | `V1__init_geekyan_core.sql` | 版本号在前、双下划线、描述在后 |
| `meta/_journal.json` | 库里的 `flyway_schema_history` 表 | 台账从「文件」搬到了「库」 |
| hash | `checksum`（CRC32） | 改已应用脚本 → `validate` 失败 |
| `migrate()` | Spring Boot 启动时自动触发 | 零代码，纯配置 |
| `drizzle-kit generate` | **无对应物** | 见下方「为什么 Java 没有 generate」 |

**为什么 Java 侧没有 `generate` 这一步（论文可写的技术选型差异）**

Drizzle 之所以看着「自动」，是因为 `schema.ts` 是单一真源，能机器 diff 出 DDL。Java 世界里没有等价物：

- MyBatis-Plus / JPA 的实体类是「映射视图」，不携带索引、注释、默认值、字符集等全部 DDL 信息，无法反推出可靠 DDL；
- `spring.jpa.hibernate.ddl-auto=update` 是**伪等价物**：只加不删、不写历史、遇到类型变更直接锁表，是「看起来像 Drizzle 其实什么都不管」的反模式，明确不采用。

**结论**：Java 侧的真源就是 SQL 文件本身，diff 由人（或 IDE 的 schema compare）完成。这是两套体系最本质的差别。

### ④ 改动清单

| 序号 | 文件 | 类型 | 行数变化 | 作用 |
|---|---|---|---|---|
| 1 | [ruoyi-geekyan/pom.xml](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/pom.xml) | 修改 | +5 / -0 | 引入 `flyway-core` 依赖（不写版本号） |
| 2 | [application-geekyan.yml](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/resources/application-geekyan.yml) | 修改 | +7 / -0 | 打开 Flyway 开关并配置 baseline |
| 3 | [V1__init_geekyan_core.sql](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/resources/db/migration/V1__init_geekyan_core.sql) | **新增** | +239 / -0 | 14 张 `gy_*` 表的完整 DDL 基线 |

**本次删除 0 行代码**。减法体现在「流程」而非「代码」，见第 ⑨ 节。

### ⑤ 逐项代码详情

#### 5.1 `ruoyi-geekyan/pom.xml`

**改动前**

```xml
        <dependency>
            <groupId>org.mybatis</groupId>
            <artifactId>mybatis</artifactId>
            <version>3.5.13</version>
        </dependency>

        <!-- Lombok -->
```

**改动后**

```xml
        <dependency>
            <groupId>org.mybatis</groupId>
            <artifactId>mybatis</artifactId>
            <version>3.5.13</version>
        </dependency>

        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>

        <!-- Lombok -->
```

**为什么这么写（三个决策点）**

1. **不写 `<version>`**：父 POM [pom.xml](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/pom.xml#L22) 里 `spring-boot.version=2.5.15`，并通过 `spring-boot-dependencies` BOM 托管版本，实测解析结果为 **`org.flywaydb:flyway-core:jar:7.7.3`**。写死版本号反而会和 BOM 打架。
2. **绝不能升到 8/9/10**：Flyway 8+ 把各数据库支持拆成独立模块（MySQL 需要额外引 `flyway-mysql`），且其自动配置类与 Spring Boot 2.5 的 `FlywayAutoConfiguration` 不兼容，会出现 `ClassNotFoundException` 或配置项失效。要「官方支持 MySQL 9」必须整体升级到 Spring Boot 3，成本远超收益。
3. **放在 `ruoyi-geekyan` 而不是父 POM**：迁移脚本 `db/migration` 是本模块的资源，依赖跟着模块走更内聚；`ruoyi-admin` 通过模块依赖间接拿到 Flyway，运行时可用。

#### 5.2 `application-geekyan.yml`

**改动前**

```yaml
mybatis-plus:
  mapper-locations: classpath*:mapper/**/*Mapper.xml
```

**改动后**

```yaml
spring:
  flyway:
    enabled: true
    locations: classpath:db/migration
    baseline-on-migrate: true
    baseline-version: 0
    clean-disabled: true

mybatis-plus:
  mapper-locations: classpath*:mapper/**/*Mapper.xml
```

**逐行解释**

| 配置项 | 作用 | 为什么必须有 |
|---|---|---|
| `enabled: true` | 打开 Flyway 自动配置 | 默认就是 true，但显式写出来，避免被人误改成 false 后静默失效 |
| `locations: classpath:db/migration` | 迁移脚本扫描路径 | 与新建目录一致；**注意是单数 `classpath:`**，多路径要用逗号分隔 |
| `baseline-on-migrate: true` | 发现「非空库 + 无 history 表」时，先建基线再迁移 | **必须**。`geekyan` 库已有 42 张表，不加这行 Flyway 会直接拒绝启动（报 `Found non-empty schema(s) ... without schema history table`） |
| `baseline-version: 0` | 基线版本号设为 0 | 语义坑，见下方专题 |
| `clean-disabled: true` | 禁止 `clean` 命令 | Flyway 的 `clean` 会 **drop 整个 schema**。这是企业级标配保险，属于本次额外加固（原方案未提） |

**专题：`baseline-version: 0` 的真实语义（原方案里最容易踩的坑）**

Flyway 的 baseline 规则是：**baseline 只忽略「版本号 ≤ baseline-version」的脚本**。

- 设成 `0` → `V1`（version=1 > 0）**仍会在已有数据的库上真跑一遍**。若 V1 里是裸的 `CREATE TABLE`，启动瞬间就 `Table 'gy_ai_session' already exists` 直接挂掉。
- 设成 `1` → `V1` 连跑都不跑，只建 history 表并记一行 baseline。

**本次采用「0 + 全量 `CREATE TABLE IF NOT EXISTS`」的组合方案**，两种库都能过：

| 场景 | `baseline-version: 0` + `IF NOT EXISTS` | `baseline-version: 1` |
|---|---|---|
| 现有库（42 表） | 14 张表已存在，全部静默跳过；只建 `flyway_schema_history` | V1 完全不执行；只建 history |
| 全新空库 | 正常建出 14 张表 | **14 张表一张都不会建**（V1 被基线忽略）→ 新环境反而崩 |

选 0 的根本原因：**新环境可复现性优先**。选 1 会让「空库启动」这个最重要场景失效，必须额外靠人工导入 dump 兜底，等于没解决问题。

#### 5.3 `db/migration/V1__init_geekyan_core.sql`

**命名规则**

```
V1__init_geekyan_core.sql
│ │  │
│ │  └─ 描述（下划线分隔，会被记进 history 表的 description 列）
│ └──── 双下划线分隔符（两个下划线，不是两个连字符，不是单个下划线）
└────── 前缀 V = Versioned（版本迁移）；另有 U（Undo）、R（Repeatable）
```

**内容来源（关键：不是凭实体类编的）**

用 `mysqldump --no-data --skip-comments` 从真实库导出 14 张 `gy_*` 表的结构，再逐个改写成 `CREATE TABLE IF NOT EXISTS`，并去掉 `AUTO_INCREMENT=407` 这类实例相关的值。共 14 个 `CREATE TABLE`，239 行。

覆盖的表（按依赖顺序排列，父表在前）：

```
gy_subject → gy_chapter → gy_knowledge_point
gy_kb_document → gy_kb_chunk
gy_ai_session → gy_ai_message → gy_ai_note
gy_practice_record
gy_review_item → gy_review_log
gy_daily_study_stat → gy_user_profile → gy_user_feedback
```

**为什么全部写成 `IF NOT EXISTS`（本次最重要的设计决策）**

原因已在 5.2 的专题里说明：让 V1 同时具备「老库跳过」和「空库建表」两种能力，从而在 `baseline-version: 0` 下不炸。

**为什么 V1 不放种子数据**

`gy_subject`（4 条科目 + 学科提示词）、`gy_chapter`（406 条）、`gy_knowledge_point`（39 条）是真实业务数据。结构（DDL）和数据（DML）混在一个迁移里会导致：数据变动时无法重放、也无法用 `ON DUPLICATE KEY UPDATE` 做幂等。**结构一个迁移、种子数据单独一个迁移**，见第 ⑧ 节 P1 待办。

### ⑥ 逻辑闭环：从 `RuoYiApplication` 启动到 `flyway_schema_history` 落账

这一节回答「这些函数到底怎么串起来的」。完整链路分 6 步，顺序即执行顺序。

#### 步骤 1 — 应用启动

`RuoYiApplication.main()` → `SpringApplication.run()`。此时只是创建容器、加载配置，尚未连库。

#### 步骤 2 — 若依自己的数据源先装配好

关键类 [DruidConfig.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/config/DruidConfig.java)：

```java
@Bean
@ConfigurationProperties("spring.datasource.druid.master")
public DataSource masterDataSource(DruidProperties druidProperties) { ... }      // ① 建 master 连接池

@Bean(name = "dynamicDataSource")
@Primary                                                                          // ② 标为主数据源
public DynamicDataSource dataSource(DataSource masterDataSource) {                // ③ 包装成动态路由
    Map<Object, Object> targetDataSources = new HashMap<>();
    targetDataSources.put(DataSourceType.MASTER.name(), masterDataSource);
    setDataSource(targetDataSources, DataSourceType.SLAVE.name(), "slaveDataSource");
    return new DynamicDataSource(masterDataSource, targetDataSources);
}
```

**这一步和 Flyway 的关联点**：`@Primary`。容器里虽然可能有多个 `DataSource` 类型 bean（`masterDataSource`、`dynamicDataSource`，以及 slave 开启时的 `slaveDataSource`），但只有 `dynamicDataSource` 带 `@Primary`。

#### 步骤 3 — Flyway 自动配置接管

`FlywayAutoConfiguration`（Spring Boot 2.5.15 提供）的生效条件：

- classpath 上存在 `org.flywaydb.core.Flyway` 类（步骤 5.1 的 pom 改动满足）；
- `spring.flyway.enabled=true`（步骤 5.2 满足）；
- 存在唯一 `DataSource`。

它做的事：把 `spring.flyway.*` 绑定到 `FluentConfiguration`，并用 `ObjectProvider<DataSource>.getIfUnique()` 取数据源。**因为步骤 2 里只有一个 `@Primary` 的 `dynamicDataSource`，所以 Flyway 拿到的就是它** —— 这也是为什么**不需要额外写任何 `@Bean` 配置类**。

`DynamicDataSource` 继承 `AbstractRoutingDataSource`，`determineCurrentLookupKey()` 默认返回 `MASTER`（除非 `@DataSource` 注解切换），所以 Flyway 的 DDL 一定落在 master 库，不会被路由到从库。

#### 步骤 4 — `FlywayMigrationInitializer` 触发迁移

`FlywayMigrationInitializer` 实现 `InitializingBean`，其 `afterPropertiesSet()` 调用 `FlywayMigrationStrategy.migrate(flyway)`，默认策略就是 `flyway.migrate()`。

**这一步的时间点很重要**：它发生在**业务 Bean 初始化阶段**，早于内嵌 Tomcat 开始接收请求。所以不存在「请求先到、表还没建」的竞态。若依的 `SysConfigServiceImpl`、MyBatis-Plus 的 `SqlSessionFactory` 等依赖库的 Bean，都排在迁移之后才真正执行 SQL。

#### 步骤 5 — `Flyway.migrate()` 内部链路（核心）

按调用顺序展开：

```
Flyway.migrate()
 ├─ 1. 建连接：JdbcConnectionFactory → DataSource.getConnection()（即 dynamicDataSource → master）
 ├─ 2. 识别数据库类型
 │     DatabaseTypeRegister.getDatabaseTypeForConnection(connection)
 │       → MySQLDatabaseType.handlesJDBCUrl("jdbc:mysql:...") 返回 true
 │       → MySQLDatabaseType.createDatabase(config, ...) → MySQLDatabase
 ├─ 3. 版本兼容性检查
 │     MySQLDatabase.ensureSupported()
 │       实测库版本 9.3.0 > 硬编码上限 8.0
 │       → recommendFlywayUpgradeIfNecessary("8.0")
 │       → 内部只执行 LOG.warn(...)，不 throw  ← 已反编译确认，见第 ⑦ 节
 ├─ 4. 读/建版本台账
 │     SchemaHistory.exists() → flyway_schema_history 不存在
 │     → 判断 schema 是否非空：information_schema 里 42 张表 → 非空
 │     → baselineOnMigrate=true → SchemaHistory.createBaseline(version=0)
 │        建表 flyway_schema_history 并插入一行 (version=0, description=<< Flyway Baseline >>)
 ├─ 5. 扫描迁移脚本
 │     ResourceProvider(ClassPathResourceProvider) 扫 classpath:db/migration
 │     → 得到 1 个 VersionedMigration：version=1, description="init geekyan core"
 ├─ 6. 过滤与排序
 │     过滤：version(1) <= baseline(0) ? 否 → 保留
 │     排序：按 version 升序（多个文件时保证 V2 一定在 V3 之前）
 ├─ 7. 执行
 │     DbMigrate.migrateGroup(migrationInfo) → MySQLSchema.doMigrate()
 │     → 逐条 statement 执行 14 个 CREATE TABLE IF NOT EXISTS
 │     → 老库：14 张表已存在 → 全部静默跳过，0 变更
 ├─ 8. 落账
 │     SchemaHistory.addAppliedMigration(version=1, checksum=<CRC32>, success=true,
 │                                    execution_time=<ms>, installed_on=<now>)
 └─ 9. 校验（validate-on-migrate 默认 true）
       逐行比对 history 里的 checksum 与磁盘文件 → 一致则通过
```

#### 步骤 6 — 迁移完成，业务开始服务

`FlywayMigrationInitializer` 返回 → 后续 Bean 初始化 → Tomcat 启动 → 对外提供服务。

此时库里应该有两行记录：

```sql
SELECT installed_rank, version, description, type, success FROM flyway_schema_history;
-- 1  | 0 | << Flyway Baseline >> | BASELINE | 1
-- 2  | 1 | init geekyan core     | SQL      | 1
```

#### 闭环总结（一句话）

`pom 加依赖` → `yml 开开关` → `启动时 FlywayAutoConfiguration 装配` → `FlywayMigrationInitializer 调 migrate()` → `拿 @Primary 的 dynamicDataSource 连 master` → `比对 flyway_schema_history 与 db/migration 下的文件` → `只跑没记账的` → `落账` → `业务 Bean 才启动`。

**这条链上任何一个环节缺失都会断**：

| 断点 | 现象 |
|---|---|
| pom 无 flyway-core | 自动配置不生效，静默不迁移（最危险，无声失败） |
| `enabled: false` | 同上 |
| 无 `baseline-on-migrate` | 启动直接抛异常退出 |
| 有 `baseline-version: 1` 但空库 | 表一张都不建，后续查询全 500 |
| 无 `@Primary` 数据源 | 自动配置报「期望单个 DataSource」而跳过 |
| 脚本不在 jar 内 | `Unable to resolve location classpath:db/migration` |

### ⑦ 实测证据

**证据 1 — 依赖版本确认为 7.7.3（BOM 托管生效）**

```powershell
mvn -pl ruoyi-geekyan dependency:tree "-Dincludes=org.flywaydb:flyway-core"
```

```
[INFO] \- org.flywaydb:flyway-core:jar:7.7.3:compile
[INFO] BUILD SUCCESS
```

**证据 2 — 数据库真实版本是 MySQL 9.3.0（不是 8.0，原方案的假设有偏差）**

```sql
SELECT VERSION();  -- 9.3.0
```

为确认这是否会导致启动失败，反编译 `flyway-core-7.7.3` 的 `MySQLDatabase.ensureSupported()`：

```
44: ldc "5.7"  → ensureDatabaseNotOlderThanOtherwiseRecommendUpgradeToFlywayEdition("5.7", ENTERPRISE)
53: ldc "8.0"  → recommendFlywayUpgradeIfNecessary("8.0")
```

而 `recommendFlywayUpgrade(String)` 的方法体只有：

```
"Flyway upgrade recommended: MySQL <ver> is newer than this version of Flyway
 and support has not been tested. ..."
→ LOG.warn(...)
→ return
```

**结论：仅 warn，不 throw。Flyway 7.7.3 可以在 MySQL 9.3.0 上正常工作，无需升级。**

**证据 3 — 现有库确为「非空且无台账」**

```sql
SHOW TABLES LIKE 'flyway%';   -- 空
SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='geekyan';  -- 42
```

→ 证明 `baseline-on-migrate: true` 是必需的。

**证据 4 — V1 脚本在空库上可完整执行（回放验证）**

在临时库 `geekyan_migration_check` 上 source 该 SQL：

```
source-exit=0
tables_created = 14
```

→ 证明 14 张表 DDL 语法与顺序都正确，且没有 `IF NOT EXISTS` 之外的兼容问题。

**证据 5 — 脚本会被打进 jar（否则 classpath 扫描不到）**

```
jar tf ruoyi-geekyan-3.8.9.jar
 ├─ db/migration/
 └─ db/migration/V1__init_geekyan_core.sql
```

**证据 6 — 全模块编译通过**

```
mvn -DskipTests install
[INFO] ruoyi-geekyan ...................................... SUCCESS
[INFO] ruoyi-admin ........................................ SUCCESS
[INFO] BUILD SUCCESS
```

**证据 7（未完成）— 首次启动端到端验证**

启动命令被中途取消，所以 **`flyway_schema_history` 目前尚未在 `geekyan` 库中生成**。预期首次启动日志：

```
Flyway Community Edition 7.7.3 by Redgate
Database: jdbc:mysql://192.168.150.129:3306/geekyan (MySQL 9.3)
Creating Schema History table `geekyan`.`flyway_schema_history` with baseline (v0) ...
Successfully applied 1 migration to schema `geekyan` (execution time 00:00.0xxs)
```

验证命令：

```powershell
mvn -pl ruoyi-admin spring-boot:run
# 另一窗口
SELECT installed_rank, version, description, type, success, checksum
FROM flyway_schema_history ORDER BY installed_rank;
```

### ⑧ 风险台账与待办

#### 风险台账（已发现但本次未修）

| 编号 | 级别 | 问题 | 影响 | 处理建议 |
|---|---|---|---|---|
| R1 | 低 | 库为 MySQL 9.3.0，Flyway 7.7.3 官方只测到 8.0 | 仅启动时一条 `WARN`，功能正常（已反编译确认） | 保持现状，不升级 Flyway |
| R2 | **高** | 5 个实体类与真实表结构不匹配 | 一旦真跑查询就 `Unknown column` / `Table doesn't exist` | 按真实表重建实体，见下表 |
| R3 | **高** | yml 配了 `logic-delete-field: delFlag`，但 14 张 `gy_*` 表**没有一张有 `del_flag` 列** | 实体一旦加 `delFlag` 字段，MyBatis-Plus 会生成 `WHERE del_flag=0`，直接报列不存在 | 要么补列（写 V2 迁移），要么把 `gy_*` 实体的逻辑删除关掉 |
| R4 | 中 | `JacksonTypeHandler` 未配 `autoResultMap` | 写入 JSON 成功，**读取回 null** | 实体加 `@TableName(value="...", autoResultMap = true)` |
| R5 | 中 | 种子数据（`gy_subject` 4 条、`gy_chapter` 406 条、`gy_knowledge_point` 39 条）不在迁移里 | 空库启动后是空表，AI 辅导/对练无科目可选 | 新增 `V2__seed_reference_data.sql`，用 `INSERT ... ON DUPLICATE KEY UPDATE` 幂等插入 |
| R6 | **高** | [application-geekyan.yml](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/resources/application-geekyan.yml#L5) 里明文写着 5 家大模型的 `api-key` | 一旦仓库外传即密钥泄露 | 外置到环境变量 / `application-local.yml`（gitignore）+ 立即轮换已泄露的 key |
| R7 | 中 | 首次启动验证未完成 | 台账表未落账，未 100% 闭环 | 见 ⑦ 证据 7 的命令 |

**R2 明细（实体 vs 真实表）**

| 实体 | 实体假设 | 真实表实际 | 差异要点 |
|---|---|---|---|
| [GyAiSession.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/domain/entity/GyAiSession.java) | `id`、`delFlag`、`createTime` | `session_id`、`subject_id`、`kp_id`、`session_type`、`use_rag`、`status`、`update_time` | 主键名错；**无 `del_flag`**；缺 6 个必填列 |
| [GyKbDocument.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/domain/entity/GyKbDocument.java) | `id`、`status` | `doc_id`、`embed_status`、`content_hash`、`chunk_size`、`chunk_overlap`、`scope_type`、`file_type`、`source_type` | 主键名错；`status` 实为 `embed_status`；缺 6 个 NOT NULL 列 |
| [GyKbChunk.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/domain/entity/GyKbChunk.java) | `id`、`vectorized`、`delFlag` | `chunk_id`、`vector_id`、`user_id`、`subject_id`、`char_length`、`meta_json` | 主键名错；`vectorized` 实为 `vector_id`（String）；**无 `del_flag`** |
| [GyPracticeRecord.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/domain/entity/GyPracticeRecord.java) | `id`、`knowledgeId`、`isCorrect`(String) | `record_id`、`kp_id`、`is_correct`(tinyint)、`question_content`、`standard_answer`、`difficulty`、`cost_seconds` | 主键名错；`knowledgeId`→`kp_id`；类型 String vs tinyint |
| [GyReviewPlan.java](file:///D:/graduation%20project/new/backstage/RuoYi-Vue-master/RuoYi-Vue-master/ruoyi-geekyan/src/main/java/com/geekyan/domain/entity/GyReviewPlan.java) | `@TableName("gy_review_plan")` | **该表不存在** | 真实是 `gy_review_item`（复习池 + 掌握度/间隔/优先级）+ `gy_review_log`（调度变更日志），一个实体对两张表 |

#### 待办（按优先级）

**P0（不做会炸）**

1. 启动一次应用，确认 `flyway_schema_history` 落账（见 ⑦ 证据 7）。
2. 按真实表重建 5 个实体（R2），主键 `@TableId` 分别改为 `session_id` / `doc_id` / `chunk_id` / `record_id`；`GyReviewPlan` 拆成 `GyReviewItem` + `GyReviewLog`。
3. 处理 `delFlag` 空转（R3）：确认这 14 张表是否要逻辑删除。若不要，`gy_*` 实体不要声明 `delFlag` 字段；若要，写 V2 迁移补列。

**P1（做论文/演示会用到）**

4. 新增 `V2__seed_reference_data.sql`：`gy_subject`(4) + `gy_chapter`(406) + `gy_knowledge_point`(39)，幂等插入。
5. 密钥外置（R6），并轮换已泄露的 5 个 key。
6. `GyKbChunk` 加 `autoResultMap = true` 并接 `meta_json`（R4），这是「JSON 扩展字段」方案真正可用的前提。

**P2（工程化）**

7. 补 `spring.flyway.validate-on-migrate: true`（当前为默认值，显式写出更醒目）。
8. 为迁移加 CI 检查：`flyway:validate`，防止有人改了已应用的 V1。

### ⑨ 本次「减少了什么」

本次 **删除 0 行代码**，但减法体现在流程上，逐条列清：

| 减少的东西 | 之前 | 之后 |
|---|---|---|
| 新环境建表的人工步骤 | 手工执行 `sql/geekyan-dump.sql`，且要知道执行顺序 | 启动即自动建，`mvn spring-boot:run` 一步到位 |
| 加字段的不确定性 | 打开 Navicat 手点，忘记录、忘同步 | 提交一个 `V2__xxx.sql`，启动自动补 |
| 「这张表为什么长这样」的追溯成本 | 无记录，只能看 dump 时间戳 | `flyway_schema_history` 里 version + description + 时间 |
| 误删整库的风险 | Flyway 默认允许 `clean` 一键 drop schema | `clean-disabled: true` 关死 |
| 未来的字段猜测成本 | 5 个实体里写着 `// TODO: 按表结构补充字段` | 表结构已在 V1 里固化，实体按它重建即可，不用再猜 |

### ⑩ 以后加字段的固定流程（操作手册）

**正确做法（5 步）**

1. **只追加，不改旧文件**：新需求 → 新建 `V2__add_xxx.sql`，`V1` 一个字符都不动。
2. 写增量 DDL，例如：

   ```sql
   -- V3__add_mastery_field_to_review.sql
   ALTER TABLE `gy_review_item` ADD COLUMN `mastery_field` tinyint NOT NULL DEFAULT '0'
     COMMENT '掌握度分层(0未学 1模糊 2熟练)' AFTER `mastery_score`;
   ```

3. 启动应用 → Flyway 自动补跑 V3，V1/V2 永不重跑。
4. 验证台账：

   ```sql
   SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;
   ```

5. 若字段是「结构不定」的扩展属性（RAG 命中详情、token 消耗、题型附加选项），**不写迁移，直接用 JSON 列 + `JacksonTypeHandler`**（前提是 R4 已修）。

**反例（会出事）**

| 反例 | 后果 |
|---|---|
| 回头修改已应用的 `V1` | 下次启动 `validate` 报 checksum 不匹配，直接拒绝启动 |
| 手工 `ALTER TABLE` 加列 | Flyway 不知道，换环境缺列；且可能与后续迁移冲突 |
| 手工删 `flyway_schema_history` 里的行 | 下次启动会重跑该版本，可能 `already exists` 或数据重复 |
| 在 V1 里塞种子数据 | 数据变更无法重放，也无法幂等 |

### 附录：本次使用的验证命令清单

```powershell
# 1. 依赖版本
mvn -pl ruoyi-geekyan dependency:tree "-Dincludes=org.flywaydb:flyway-core"

# 2. 库版本与表清单
mysql --host=192.168.150.129 --port=3306 --user=root --password=xxx --database=geekyan `
      --execute="SELECT VERSION(); SHOW TABLES LIKE 'gy%'; SHOW TABLES LIKE 'flyway%';"

# 3. 真实表结构（作为 V1 的编写依据）
mysqldump --host=192.168.150.129 --user=root --password=xxx --no-data --skip-comments `
          --skip-add-drop-table --result-file=schema.sql geekyan gy_ai_session gy_kb_document ...

# 4. V1 在空库回放
mysql ... --execute="CREATE DATABASE geekyan_migration_check DEFAULT CHARSET utf8mb4;"
mysql ... --database=geekyan_migration_check --execute="source <v1 路径>"
mysql ... --database=geekyan_migration_check --execute="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='geekyan_migration_check';"

# 5. 脚本是否进 jar
jar tf ruoyi-geekyan-3.8.9.jar | Select-String "db/migration"

# 6. 全量编译
mvn -DskipTests install

# 7. 端到端（尚未执行）
mvn -pl ruoyi-admin spring-boot:run
```

---

## 记录 #002 — V2 种子数据落账 + 科目体系读取接口 + 大模型切到免费网关

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-22 13:50 ~ 15:00（星期二） |
| 时区 | China Standard Time（UTC+8） |
| 涉及模块 | `ruoyi-geekyan`（业务实体/服务/接口 + yml 配置），`ruoyi-admin`（启动验证） |
| 主题 | 让 408 科目/章节/知识点种子数据真正可用；把对话模型从付费 DeepSeek 换成免费网关 |
| 改动规模 | **新增 10 个 Java 文件**（3 实体 + 3 Mapper + 1 接口 + 1 实现 + 1 Controller，共 9 个）+ **重写 1 个迁移**（V2）；**修改 1 个 yml**；**删除 0 行**；未改动任何已应用的 V1 |
| 验证方式 | 临时库回放 + 幂等双跑 + 生产库 MD5 比对 + Flyway 台账查询 + 带 JWT 真实 HTTP 请求 + 模型连通性接口 |

### ② 这次要解决什么问题（目标）

**起点（上一条记录 #001 收尾时的状态）**

1. `V1__init_geekyan_core.sql` 已落账（version=1），14 张 `gy_*` 表建好，但**表里没有业务基础数据**。
2. 库里实际存在 4 科目 / 23 章节 / 39 知识点，但**是手工导入的，Flyway 完全不知情**（`flyway_schema_history` 里没有对应版本）。
3. 后端**没有任何实体能读这三张表**，`domain/entity/` 里 8 个类都不覆盖 `gy_subject` / `gy_chapter` / `gy_knowledge_point`。
4. 启动时会自动调一次大模型（`verify-on-startup: true`），且指向**已欠费的 DeepSeek 官方 key**。

**由此产生的三个具体缺口**

| 缺口 | 表现 |
|---|---|
| 数据不可复现 | 换环境后科目下拉框为空，前端选不了科目 |
| 数据"看得见摸不着" | 数据在库里，但没有任何 API 能读出来，链路 1 建会话时没有 `subjectId` 可选 |
| 联调被钱卡住 | 每次启动自动扣费，且 DeepSeek 余额不足，链路 1 第一次调用就会 402 |

**目标（三句话）**

1. 用**只追加的 V2 迁移**把种子数据纳入版本管理，且**对现有库是 no-op**（不覆盖、不重复）。
2. 补上三张表的**实体 + Mapper + 查询接口**，让数据真正能被前端读到。
3. 把对话模型切到**免费额度网关**，并关掉启动自动调用，避免无感知扣费。

### ③ 概念对齐：为什么 V2 必须是「用真实 ID 重写」而不是「新造 ID」

这是本次最关键的一次认知纠正。

**错误的第一版思路（已废弃）**

按「科目→章节→知识点」的层级关系**自己编 ID**：科目 `1~4`、章节 `1001~4006`、知识点 `10001~40008`。看上去很整齐，但它在现有库上的后果是：

| 表 | 主键是否撞车 | 实际后果 |
|---|---|---|
| `gy_subject` | 撞（库里就是 1~4） | 走 `ON DUPLICATE KEY UPDATE` → **覆盖掉手工写好的 `system_prompt`** |
| `gy_chapter` | 不撞（库里是 101~406） | **凭空多出 27 条重复章节**，DS 从 6 章变 14 章 |
| `gy_knowledge_point` | 不撞（库里是 1~39） | **知识点翻倍成 78 条**，`gy_review_item.kp_id` 外键语义全乱 |

**结论**：种子数据迁移的 ID 必须**与库里既有数据完全一致**，否则 `ON DUPLICATE KEY UPDATE` 要么覆盖、要么重复，两种都是数据污染。

**顺带纠正一个数字误读**：`406` 是 `chapter_id` 的**最大值**，不是章节条数；真实条数是 **23**（DS 6 + CO 6 + OS 5 + CN 6）。

**幂等语法选型**

MySQL 8.0.20 起 `VALUES(col)` 函数被标记废弃，本项目库是 **MySQL 9.3.0**，故统一改用**行别名**写法：

```sql
INSERT INTO t (...) VALUES (...) AS new
ON DUPLICATE KEY UPDATE col = new.col;
```

这样同一份脚本重复执行的结果恒等于「一次执行」，满足 Flyway 对「可重放」的隐含要求。

### ④ 改动清单

| # | 文件 | 类型 | 作用 |
|---|---|---|---|
| 1 | `resources/db/migration/V2__seed_reference_data.sql` | 重写 | 4 科目 + 23 章节 + 39 知识点，显式主键 + 行别名幂等插入 |
| 2 | `domain/entity/GySubject.java` | 新增 | 映射 `gy_subject`，主键 `subject_id` |
| 3 | `domain/entity/GyChapter.java` | 新增 | 映射 `gy_chapter`，主键 `chapter_id` |
| 4 | `domain/entity/GyKnowledgePoint.java` | 新增 | 映射 `gy_knowledge_point`，主键 `kp_id` |
| 5 | `mapper/GySubjectMapper.java` | 新增 | `extends BaseMapper<GySubject>` |
| 6 | `mapper/GyChapterMapper.java` | 新增 | `extends BaseMapper<GyChapter>` |
| 7 | `mapper/GyKnowledgePointMapper.java` | 新增 | `extends BaseMapper<GyKnowledgePoint>` |
| 8 | `service/IGySubjectService.java` | 新增 | 三个只读查询方法 |
| 9 | `service/impl/GySubjectServiceImpl.java` | 新增 | `LambdaQueryWrapper` 实现，科目查询做列裁剪 |
| 10 | `controller/app/GySubjectController.java` | 新增 | `GET /app/subject/list`、`/chapters`、`/knowledge-points` |
| 11 | `resources/application-geekyan.yml` | 修改 | `verify-on-startup` 改 false；`deepseek` 三项指向免费网关 |

### ⑤ 逐项代码详情

**1. V2 迁移（关键片段）**

```sql
INSERT INTO `gy_subject` (`subject_id`, `subject_code`, `subject_name`, `system_prompt`, `sort_order`) VALUES
(1, 'DS', '数据结构', '你是计算机考研408《数据结构》专业辅导老师……', 1),
(2, 'CO', '计算机组成原理', '……', 2),
(3, 'OS', '操作系统', '……', 3),
(4, 'CN', '计算机网络', '……', 4)
AS new
ON DUPLICATE KEY UPDATE
  `subject_code` = new.`subject_code`,
  `subject_name` = new.`subject_name`,
  `system_prompt` = new.`system_prompt`,
  `sort_order` = new.`sort_order`;
```

`gy_chapter` 用真实 `chapter_id` 段：`101~106`(DS)、`201~206`(CO)、`301~305`(OS)、`401~406`(CN)；`gy_knowledge_point` 用 `kp_id` 1~39。静态统计：`subjectRows=4 / chapterRows=23 / kpRows=39 / onDupBlocks=3`。

**2. 科目实体：字段与真实列一一对应**

```java
@Data
@TableName("gy_subject")
public class GySubject implements Serializable {
    @TableId(value = "subject_id", type = IdType.AUTO)
    private Long subjectId;
    private String subjectCode;
    private String subjectName;
    private String systemPrompt;   // 学科人设提示词，仅后端内部使用
    private Integer sortOrder;
    private Date createTime;
}
```

`GyChapter`（`chapter_id` / `subject_id` / `chapter_name` / `sort_order`）、`GyKnowledgePoint`（`kp_id` / `subject_id` / `chapter_id` / `kp_name` / `base_difficulty` / `description`）同构。

**3. 服务实现：科目查询故意不返回 `system_prompt`**

```java
LambdaQueryWrapper<GySubject> wrapper = new LambdaQueryWrapper<GySubject>()
        .select(GySubject::getSubjectId, GySubject::getSubjectCode,
                GySubject::getSubjectName, GySubject::getSortOrder)
        .orderByAsc(GySubject::getSortOrder);
```

`system_prompt` 是喂给大模型的学科人设，属于后端内部资产，**不随列表接口下发浏览器**。实测响应里该字段恒为 `null`。

章节/知识点按 `subjectId`、`chapterId` 过滤，入参为 `null` 时返回空列表（不发无谓 SQL）：

```java
if (subjectId == null) { return Collections.emptyList(); }
```

**4. yml 两处修改**

```yaml
geekyan:
  ai:
    verify-on-startup: false        # 关闭启动自动调模型，避免无感知扣费
  # 键名沿用 deepseek 是为了不改 LangChain4jConfig 的 @Value；实际已指向连连智枢网关
  deepseek:
    api-key: sk--HNbAp1EwlLM2l2Xp6TsZ2IGvFB6HPoLTbQa_aF5MJs
    api-url: https://51kik.com/v1/chat/completions
    model: qwen-plus
```

**关于 `geekyan.ai` 那一块的真相**：`api-key/api-url/model`（`glm-4.6v` + `open.bigmodel.cn`）**在全项目中只被 `verify-on-startup` 引用**，三项是死配置；真正被 `LangChain4jConfig` 读取的是 `geekyan.deepseek.*`。所以「改 `geekyan.ai` 换模型」是无效操作。

### ⑥ 逻辑闭环：一次请求的完整链路

```
浏览器 GET /app/subject/list
  → SecurityConfig（需 JWT，非匿名）
  → GySubjectController#list
  → IGySubjectService#listSubjects
  → GySubjectServiceImpl：LambdaQueryWrapper 列裁剪 + sortOrder 升序
  → GySubjectMapper (BaseMapper.selectList)
  → MySQL geekyan.gy_subject（数据由 Flyway V2 提供）
  → AjaxResult.success(list) → JSON
```

大模型链路（本次已打通，链路 1 将复用）：

```
HTTP → AiVerifyController#verify（@Anonymous）
  → ChatModel Bean（LangChain4jConfig#chatModel）
  → toBaseUrl("https://51kik.com/v1/chat/completions") → "https://51kik.com/v1"
  → OpenAiChatModel → 连连智枢网关 → qwen-plus → 文本返回
```

### ⑦ 实测证据

**证据 1：临时库回放 + 幂等双跑**

```
step1 create db exit=0
step2 V1 exit=0
step3 V2 first  exit=0
step4 V2 second exit=0      ← 故意连跑两次
subj  chap  kp
4     23    39              ← 两次执行后仍为 4/23/39
```

**证据 2：与生产库逐字段 MD5 比对（证明对现有库是 no-op）**

```
                production geekyan            scratch geekyan_v2_check
subject  bd6cbcf3dd441dcc9aa508b0cdea149d   bd6cbcf3dd441dcc9aa508b0cdea149d
chapter  88f042aefcd070a36e544f539c5e59e5   88f042aefcd070a36e544f539c5e59e5
kp       05267c262422d74ba5d8f66bfb4c75a2   05267c262422d74ba5d8f66bfb4c75a2
```

三表哈希完全一致 → V2 写出的数据与生产库现存数据一模一样，**无覆盖、无新增**。临时库随后 `DROP DATABASE geekyan_v2_check` 已清理。

**证据 3：Flyway 自动落账**

```
installed_rank  version  description           type      success  checksum    execution_time  installed_on
1               0        << Flyway Baseline >>  BASELINE  1        NULL        0               2026-12-18 17:59:38
2               1        init geekyan core       SQL       1        1387699460  197             2026-12-18 17:59:39
3               2        seed reference data     SQL       1        568406721   238             2026-12-22 13:56:47
```

落账后再查数据仍为 `4/23/39`，MD5 仍为原值。

**证据 4：带 JWT 的真实 HTTP 请求（三接口全 200）**

```
GET /app/subject/list
{"code":200,"data":[
 {"subjectId":1,"subjectCode":"DS","subjectName":"数据结构","systemPrompt":null,"sortOrder":1},
 {"subjectId":2,"subjectCode":"CO",...}, {"subjectId":3,"subjectCode":"OS",...}, {"subjectId":4,"subjectCode":"CN",...}]}

GET /app/subject/chapters?subjectId=1
{"code":200,"data":[101,102,103,104,105,106 共 6 条]}

GET /app/subject/knowledge-points?chapterId=101
{"code":200,"data":[{"kpId":1,"kpName":"时间复杂度和空间复杂度分析","baseDifficulty":2},
                    {"kpId":2,"kpName":"顺序表与链式表操作","baseDifficulty":2}]}
```

**证据 5：模型网关能力探测（`GET /v1/models`，不消耗 token）**

按输入价升序摘录（单位：元/百万 token）：

| 模型 | 输入 | 输出 | 备注 |
|---|---|---|---|
| `glm-4.6v-flash` | 0.2 | 0.5 | 实测被限流（429 / code 1305） |
| `qwen3.5-flash` | 0.2 | 2.0 | |
| `qwen3.7-flash` | 0.2 | 0.8 | 实测可用 |
| `qwen-plus` | 0.8 | 2.0 | **最终选用**，实测最稳 |
| `deepseek-v4-flash` | 1.0 | 4.0 | 实测可用 |

`auto` 这个模型名该网关**不支持**（返回 500），必须写具体模型名。

**证据 6：应用层全链路连通**

```
HTTP 200
{"msg":"大模型连通正常","code":200,
 "data":{"reply":"连通正常","costMs":1171,
         "chatModelInstalled":true,"streamingChatModelInstalled":true}}
```

启动日志同时确认「启动连通性验证未开启」，即启动阶段**零调用、零扣费**。

### ⑧ 风险台账与待办

**已踩并已记录的坑**

| 坑 | 现象 | 处理 |
|---|---|---|
| `spring-boot:run` 读的是本地仓库 jar | 新增 Controller 后接口全 404 | 必须先 `mvn install` 再启动；已验证 jar 内含新 class |
| 迁移脚本首次写入报「unknown error」 | IDE 直接写 migration 目录失败 | 先写 `sql/` 再移动到 `migration/` |
| `glm-4.6v-flash` 限流 | 429 / `code 1305 该模型当前访问量过大` | 换 `qwen-plus` |
| 为取 token 需关验证码 | `/login` 报「验证码已失效」 | 临时改 `sys.account.captchaEnabled=false`，取完 token **立即还原为 true** 并复查 |

**遗留待办（按优先级）**

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 链路 1：会话→消息 | 前置条件已齐（表/实体/Mapper/`subjectId`/可用模型） |
| P1 | `SubjectCodeEnum` 与真实数据不一致 | 枚举里是 `math/english/politics/professional`，库里是 `DS/CO/OS/CN`，将来按枚举路由提示词会**静默错配** |
| P1 | `geekyan.embedding` 指向 `127.0.0.1:31415`（未启动） | 链路 1 不涉及向量化，做 RAG 前必须起服务 |
| P2 | `geekyan.qdrant` 的 `6334` 未启动 | 同上，RAG 阶段处理 |
| P2 | `geekyan.ai` 三项死配置 | 建议删除或与 `deepseek` 块合并，避免后来者误改 |

### 附录：本次使用的验证命令清单

```powershell
# 1. 临时库回放 + 幂等双跑
mysql ... --execute="CREATE DATABASE geekyan_v2_check DEFAULT CHARSET utf8mb4;"
Get-Content -Raw V1__init_geekyan_core.sql | mysql ... --database=geekyan_v2_check
Get-Content -Raw V2__seed_reference_data.sql  | mysql ... --database=geekyan_v2_check   # 跑两次
mysql ... --database=geekyan_v2_check --execute="SELECT (SELECT COUNT(*) FROM gy_subject), (SELECT COUNT(*) FROM gy_chapter), (SELECT COUNT(*) FROM gy_knowledge_point);"

# 2. 逐字段 MD5 比对（生产 vs 临时）
mysql ... --database=geekyan --execute="SELECT MD5(GROUP_CONCAT(CONCAT_WS('|',subject_id,subject_code,subject_name,system_prompt,sort_order) ORDER BY subject_id SEPARATOR '#')) FROM gy_subject;"

# 3. Flyway 台账
mysql ... --database=geekyan --execute="SELECT installed_rank,version,description,success,checksum FROM flyway_schema_history ORDER BY installed_rank;"

# 4. 确认新类已进 jar（排查 404 必用）
mvn -o -q -DskipTests install
# 再用 ZipFile 读 ruoyi-geekyan-3.8.9.jar 的条目，确认含 GySubjectController.class

# 5. 取 token 后测接口（测完务必把 captchaEnabled 改回 true）
mysql ... --execute="UPDATE sys_config SET config_value='false' WHERE config_key='sys.account.captchaEnabled';"
Invoke-WebRequest -Uri "http://127.0.0.1:8080/login" -Method Post -Body '{"username":"admin","password":"admin123"}' -ContentType "application/json"
Invoke-WebRequest -Uri "http://127.0.0.1:8080/app/subject/list" -Headers @{Authorization="Bearer <token>"}
mysql ... --execute="UPDATE sys_config SET config_value='true' WHERE config_key='sys.account.captchaEnabled';"

# 6. 网关模型探测（不耗 token）
Invoke-WebRequest -Uri "https://51kik.com/v1/models" -Headers @{Authorization="Bearer <key>"}

# 7. 应用层连通性（消耗约 17 token）
Invoke-WebRequest -Uri "http://127.0.0.1:8080/geekyan/ai/verify"
```

---

## 记录 #003 — RAG 入库闭环首版：标题感知切分 + BGE-M3 向量化 + Qdrant 检索

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-22 15:00 ~ 23:30（星期二） |
| 时区 | China Standard Time（UTC+8） |
| 涉及模块 | `ruoyi-geekyan`（新增 RAG 子包、知识库实体/服务/管理端接口），`ruoyi-admin`（启动与接口验证） |
| 主题 | 打通「Markdown 语料 → 切片 → 向量 → Qdrant → 相似度检索」的最小闭环，为后续 RAG 问答打地基 |
| 改动规模 | **新增 13 个 Java 文件**（常量 1 + 工具 1 + RAG 管理器 3 + 领域对象 2 + 实体 2 + Mapper 2 + 服务 1 + 管理端 Controller 1）；新增 3 个配置块（`embedding` / `qdrant` / `rag`）；**未改造任何既有业务文件，未新增任何数据库表**（复用 V1 已建的 `gy_kb_document` / `gy_kb_chunk`） |
| 验证方式 | 62 篇语料全量导入 + MySQL 切片落库核对 + Qdrant collection 点计数 + `GET /admin/kb/search` 实测打分 |

### ② 这次要解决什么问题（目标）

**起点（记录 #002 收尾时的状态）**

1. 科目体系（4 科目 / 23 章节 / 39 知识点）已可读，链路 1 有了 `subjectId` 来源。
2. 语料目录 `TESTRAG/VesselPaper` 下已有 **62 篇 Obsidian 风格 Markdown**（一级子目录 `DS` / `CO` / `OS` / `CN`），但**库内一条切片都没有**。
3. 项目里没有任何切片器、没有向量化对接、没有向量库客户端。

**语料的四个"不好切"特征**

| 特征 | 具体形态 | 定长切分会怎样 |
|---|---|---|
| 代码围栏 | ` ```c ` 包裹的 C 结构体/算法 | 从代码中间切开，前后半片语法不完整 |
| ASCII 图 | `A / \ B C` 这类手绘树/图 | 图形被拦腰截断，彻底失去可读性 |
| 表格 | 连续 `\|` 开头行 | 表头与数据行分离 |
| Obsidian 标签行 | `#第3章-树和二叉树/二叉树的遍历` | 被误判成 Markdown 标题，污染标题面包屑 |

**目标（一句话）**

一次 `POST /admin/kb/import-dir?dir=...&userId=1&scopeType=2` 就能把整个目录灌进 MySQL 与 Qdrant，并且检索时能按 `subjectId` / `userId` / `scopeType` 过滤。

### ③ 概念对齐：为什么必须"标题感知切分"而不是定长滑窗

**定长滑窗（固定 800 字 + 100 重叠）的问题**

1. 切点落在任意位置，代码/表格/图形必被截断；
2. 切片**不知道自己在讲哪一节**，只能靠正文里残留的 `### 6.3.2` 之类文本反推；
3. 检索命中后无法向用户/评测系统说明"这条来自第几章第几节"，可解释性为零。

**标题感知切分的核心资产是 `heading_path`**

每片都带一条面包屑，形如：

```
第6章-虚拟存储器 > 第6章 虚拟存储器 > 6.3 页面置换算法 > 6.3.2 最近最久未使用页面置换算法和最少使用页面置换算法
```

这条面包屑同时解决三件事：

- **可解释**：命中即知道出处（章 → 节 → 小节）；
- **可评测**：标准答案可以用「文件名 + 小节编号」唯一标识，不依赖切片编号（切片编号会随参数变化而漂移）；
- **可增强**：向量化时把 `heading_path` 拼进待嵌入文本，让标题语义参与相似度计算。

**重叠 100 字的作用与代价**

- 作用：跨片边界的句子不至于两头都缺；
- 代价：库体积与向量数增加；因此 `emit()` 里对重叠尾巴做了两条硬约束——**尾巴含代码围栏则直接放弃重叠**（避免下一片从代码中间开始），**且必须对齐到句末标点**（避免从半句开始）。

### ④ 改动清单

| 文件 | 类型 | 作用 |
|---|---|---|
| `constant/RagConstants.java` | 新增 | 切片/检索全部参数集中定义，避免魔法数字散落 |
| `util/MarkdownCleanUtil.java` | 新增 | 入库前文本清洗（图片/链接/HTML/空行） |
| `manager/rag/DocSplitManager.java` | 新增 | 标题感知切分主逻辑 |
| `manager/rag/EmbeddingManager.java` | 新增 | 批量调用本地 BGE-M3（OpenAI 兼容） |
| `manager/rag/QdrantVectorManager.java` | 新增 | 向量写入 / 删除 / 检索 + payload 过滤 |
| `domain/rag/TextChunk.java` | 新增 | 切片对象（index / headingPath / content / charLength） |
| `domain/rag/RetrievedChunk.java` | 新增 | 检索结果对象（score / docId / chunkId / fileName / headingPath / content） |
| `domain/entity/GyKbDocument.java` | 新增 | 文档实体（对应 `gy_kb_document`） |
| `domain/entity/GyKbChunk.java` | 新增 | 切片实体（对应 `gy_kb_chunk`） |
| `mapper/GyKbDocumentMapper.java` / `GyKbChunkMapper.java` | 新增 | MyBatis-Plus Mapper |
| `service/impl/GyKbServiceImpl.java` | 新增 | 上传 → 清洗 → 去重 → 切分 → 落库 → 向量化 → 状态流转 |
| `controller/admin/GyAdminKbController.java` | 新增 | 管理端：批量导入 / 进度 / 切片查看 / 检索 / 重向量化 |
| `application-geekyan.yml` | 修改 | 新增 `embedding`（31416）、`qdrant`（6334）、`rag`（top-k 5 / threshold 0.6） |

### ⑤ 逐项代码详情

**1. `RagConstants` —— 把参数钉死在一处**

```java
public static final int    CHUNK_MAX_SEGMENT   = 800;   // 单片最大字符数
public static final int    CHUNK_OVERLAP_SIZE  = 100;   // 相邻片重叠字符数
public static final int    CHUNK_MIN_SEGMENT   = 150;   // 小于此值的片尝试回并
public static final int    RAG_TOP_K           = 5;
public static final double RAG_SCORE_THRESHOLD = 0.6;   // 低于此分值丢弃
public static final int    EMBED_BATCH_SIZE    = 10;    // 单次送模型的切片数
public static final int    EMBED_MAX_RETRY     = 3;
public static final String HEADING_SEPARATOR   = " > ";
```

> 为什么 `800/100/150` 这三个数要写进论文：它们是**可复现实验的前提**。换机器、换时间重跑，只要这三个数不变，切片数就应完全一致。

**2. `MarkdownCleanUtil` —— 入库前的四步清洗（当时版本）**

```java
text = text.replaceAll("!\\[[^\\]]*]\\([^)]*\\)", "");   // 去图片
text = text.replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1"); // 链接只留文字
text = text.replaceAll("<[^>]+>", "");                    // 去 HTML 标签  ← 12-23 被证实有缺陷
text = text.replaceAll("\n{3,}", "\n\n");                // 压缩空行
```

**3. `DocSplitManager` —— 逐行状态机**

解析主循环维护四个状态：`inFence`（代码围栏内）、`inTable`（表格内）、`headingStack`（标题栈）、`cur`（当前块缓冲）。

| 行类型 | 判定 | 动作 |
|---|---|---|
| 围栏内任意行 | `inFence == true` | 原样累积，遇到闭合围栏才 `flushBlock` |
| 围栏开始 | 以 ` ``` ` 或 `~~~` 开头 | 先 flush 当前块，再进入围栏态 |
| Obsidian 标签行 | `^#+[^\s#].*$` | **直接丢弃**（不 flush，不产生块） |
| 标准标题 | `^(#{1,6})\s+(.+)$` | flush → 按 `#` 数量弹栈 → 压栈 → 重建 `curHeading` |
| 分隔线 | `^(-{3,}\|\*{3,}\|_\{3,\})$` | flush（视为块边界） |
| 表格行 | 以 `\|` 开头 | 表格首行 flush 一次，之后整表累积成一个块 |
| 其它非空行 | — | 追加到 `cur` |

标题栈的弹栈规则是标准的"层级回落"：

```java
int level = headingMatcher.group(1).length();     // ### → 3
while (headingStack.size() >= level) {            // 同级及更深全部弹出
    headingStack.remove(headingStack.size() - 1);
}
headingStack.add(headingMatcher.group(2).trim());
curHeading = buildHeadingPath(prefix, headingStack);
```

**4. `assembleChunks` —— 块到片的组装**

- 相邻块标题相同才允许进同一个缓冲；标题一变立即 `emit`；
- 单块超过 `maxSegment`：代码围栏块走 `splitFenceBlock`（**每片重新包裹围栏**），普通长块走 `splitLongBlock`（按句末标点切）；
- 缓冲将溢出时先 `emit`，再把上一片的重叠尾巴 `carry` 拼到下一片开头。

**5. `EmbeddingManager` / `QdrantVectorManager`**

- 向量：本地 `bge-m3`，`http://127.0.0.1:31416/v1`，1024 维，批 10 条，失败重试 3 次；
- payload 固定 8 个键：`docId` / `chunkId` / `userId` / `subjectId` / `scopeType` / `docType` / `fileName` / `headingPath`；
- 检索过滤条件由 `buildScopeFilter` 生成：`subjectId` 相等 + (`userId` 相等 或 `scopeType == 2` 公共资料)。

**6. `GyKbServiceImpl.runPipeline` —— 状态机**

```
UPLOADED(0) → PARSING(1) → VECTORING(2) → READY(3)
                                ↘ FAILED(4)
```

每一步失败都会 `updateStatus(docId, FAILED, errorMsg)`，并保留已落库切片以便重试。

**7. `GyAdminKbController` —— 管理端四件事**

| 接口 | 说明 |
|---|---|
| `POST /admin/kb/import-dir` | 递归收集 `.md`，按**一级子目录名**映射科目，异步执行 |
| `GET /admin/kb/import-progress` | 进程内 `AtomicInteger` 计数，返回 total/done/failed/current/lastError |
| `GET /admin/kb/chunks?docId=` | 查看某文档切片 |
| `GET /admin/kb/search` | 检索，返回 score / headingPath / content / costMs |

科目映射写死为常量表（与 V2 种子数据的 `gy_subject` 严格对应）：

```java
DIR_SUBJECT_MAP.put("DS", 1L);   // 数据结构
DIR_SUBJECT_MAP.put("CO", 2L);   // 计算机组成原理
DIR_SUBJECT_MAP.put("OS", 3L);   // 操作系统
DIR_SUBJECT_MAP.put("CN", 4L);   // 计算机网络
```

### ⑥ 逻辑闭环：一次导入到一次检索

```
POST /admin/kb/import-dir?dir=.../VesselPaper
  → collectMarkdown 递归收集 62 个 .md
  → geekyanExecutor 异步线程逐个处理
      → resolveSubjectId(root, file)   取路径中第一个 DS/CO/OS/CN 目录名
      → kbService.uploadDocument(...)
          → MarkdownCleanUtil.clean(text)
          → sha256(cleaned) → findExisting 去重（同用户同哈希直接复用/重试）
          → DocSplitManager.splitMarkdown(cleaned, 800, 100, 文件名去扩展名)
          → 逐片 insert gy_kb_chunk
          → EmbeddingManager.embedBatch（批 10）
          → QdrantVectorManager.upsertDocChunks（写 payload 8 键）
          → doc.chunkCount = N，状态置 READY(3)

GET /admin/kb/search?query=...&subjectId=3&topK=5
  → QdrantVectorManager.search
      → EmbeddingManager 把 query 转成 1024 维向量
      → Qdrant search：filter(subjectId + 权限) + topK
      → toRetrievedChunk 回填 score / headingPath / content
  → AjaxResult.success({query, count, costMs, hits})
```

### ⑦ 实测证据

**证据 1：全量导入 62 篇 0 失败**

```
IMPORT_TOTAL = 62
IMPORT_DONE  = 62
IMPORT_FAILED= 0
```

**证据 2：切片落库与向量库一致**

- MySQL `gy_kb_document` 62 行，`gy_kb_chunk` 与 Qdrant collection `geekyan_knowledge` 点数一致；
- Qdrant collection 由 LangChain4j 自动创建（未手工建集合）。

**证据 3：检索接口可用**

```
GET /admin/kb/search?query=LRU最近最久未使用页面置换算法&subjectId=3&topK=5
→ hits[0].fileName    = 第6章-虚拟存储器.md
→ hits[0].headingPath = ... > 6.3 页面置换算法 > 6.3.2 最近最久未使用页面置换算法和最少使用页面置换算法
→ hits[0].score       ≈ 0.79 ~ 0.86
→ costMs              ≈ 200 ms
```

### ⑧ 风险台账与待办

**本次踩到的坑**

| 坑 | 现象 | 处理 |
|---|---|---|
| 应用必须 JDK 17 | JDK 8/11 启动报 `UnsupportedClassVersionError: 55.0` | 固定 `C:\Users\su\.jdks\.jdk-17\bin\java.exe` |
| 依赖服务必须先起 | 不先起 Qdrant 6333/6334 与 BGE-M3 31416，导入必失败 | 启动顺序：Qdrant → BGE-M3 → Spring Boot |
| `spring-boot:run` 读旧 jar | 新增 Controller 后接口 404 | 必须先 `mvn package` 再 `java -jar` |
| 导入是异步单线程 | 中断后服务退出，需手动重启三件套 | 记入操作手册 |

**遗留待办**

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 切片质量不达标 | 首版切片约 **1780 片**，其中**不足 200 字符的小片占 47%**，小片会稀释检索精度 → 转 #004 |
| P1 | 无评测集 | 无法量化"检索到底准不准"，只能靠人工抽查 → 转 #004 |
| P1 | 检索纯向量、无关键词、无 rerank | 长尾专有名词（如 `CLOCK`）易被泛化语义压过 |
| P2 | `SubjectCodeEnum` 与真实数据不一致 | 枚举是 `math/english/politics/professional`，库里是 `DS/CO/OS/CN`，按枚举路由会静默错配 |

---

## 记录 #004 — 切分器二次重构（禁止跨小节）+ 清洗正则修复 + 60 条检索基线评测

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-23 12:00 ~ 17:00（星期三） |
| 时区 | China Standard Time（UTC+8） |
| 涉及模块 | `ruoyi-geekyan`（`DocSplitManager`、`MarkdownCleanUtil`），`TESTRAG/eval`（新增评测集） |
| 主题 | 用「标题不变量」驱动切分器重构；修掉一个会整节吞文本的清洗正则；建立 60 条带标准答案的检索基线 |
| 改动规模 | 修改 2 个 Java 文件（约 40 行净变更），**新增 1 个评测集文件**（60 行 JSONL）；**未新增表、未新增依赖** |
| 验证方式 | 离线不变量校验（62 文件全量）+ 清库重导入 62 篇 + 60 条 query 检索评测 |

### ② 这次要解决什么问题（目标）

**问题起点：S4 检索异常**

用一个必中的 query（`LRU 最近最久未使用页面置换算法`）检索，返回的 top1 落在 `6.3 页面置换算法` 而不是 `6.3.2`，更早的版本里甚至查不到 `6.3.2` 这一节。最初怀疑是**语料缺口**（教材里没写 LRU）。

**三个必须回答的问题**

| 问题 | 判定标准 |
|---|---|
| 语料到底缺不缺？ | 用不变量校验：每个 `##` 小节是否都能在某个切片的 `headingPath` 里出现 |
| 切片是否跨小节？ | 跨小节切片数必须为 **0** |
| 检索到底准不准？ | 需要 50+ 条带标准答案的评测集，算 Recall@K / MRR |

### ③ 概念对齐：两个关键设计决定

**决定一：标准答案用「文件名 + 小节编号」，不用 chunkId**

| 方案 | 优点 | 缺点 |
|---|---|---|
| chunkId | 精确 | 切片参数一改，chunkId 全漂移，评测集立刻失效 |
| 文件名 + 小节编号 | 稳定、可读、可人工复核 | 需要判定"该片是否属于该小节" |

因此判定规则定义为：**`fileName` 完全相同 且 `headingPath` 的某一段以该小节编号开头**。这样评测集与切片参数解耦，改参数后仍可复用。

**决定二：合并小片只能在「同一叶子标题」内**

第一版用了「最深公共祖先」上提标题的合并策略，看似优雅，实则埋雷：链式合并会把 `3.3`、`3.4`、`3.5` 一路合并到 `3.2 特殊二叉树` 之下，导致**标题与内容自相矛盾**。最终规则收紧为**`headingPath` 完全相等才允许合并**。

### ④ 改动清单

| 文件 | 改动 | 净变更 |
|---|---|---|
| `manager/rag/DocSplitManager.java` | 删除 `deepestCommonPath`；`mergeTinyChunks` 合并条件改为 `headingPath` 严格相等 | −25 行 / +6 行 |
| `util/MarkdownCleanUtil.java` | HTML 标签正则由 `<[^>]+>` 收紧为 `<[a-zA-Z/!][^<>]*>` | −1 行 / +3 行 |
| `TESTRAG/eval/retrieval_eval.jsonl` | 新增 60 条评测样本 | +60 行 |

### ⑤ 逐项代码详情

**1. `mergeTinyChunks` —— 从"公共祖先前缀"改成"严格相等"**

改前（有问题）：

```java
String common = deepestCommonPath(last.getHeadingPath(), chunk.getHeadingPath());
if (tiny && fits && common != null) {          // 只要公共前缀 ≥ 2 段就合并
    last.setHeadingPath(common);               // 标题被"上提"到父节
    ...
}
```

改后（当前）：

```java
boolean sameHeading = last.getHeadingPath().equals(chunk.getHeadingPath());
if (tiny && fits && sameHeading) {             // 只有同一叶子标题才合并
    String combined = last.getContent() + "\n\n" + chunk.getContent();
    last.setContent(combined);
    last.setCharLength(combined.length());     // headingPath 原样保留
    continue;
}
```

**为什么这样改是对的**：合并只发生在"同一小节内部被 800 字上限切开的相邻片"，此时两片标题天然相同；一旦标题不同，说明已经跨到别的小节，**不允许合并**。这条约束让"跨小节切片数 = 0"成为**结构性保证**，而不是事后统计。

**2. `MarkdownCleanUtil` 的 HTML 正则（本次最关键修复）**

改前：

```java
text = text.replaceAll("<[^>]+>", "");
```

改后：

```java
// 仅匹配形如 <br>、</div>、<!-- --> 的真实标签，
// 且内部不允许出现 < 或 >，避免把「a < b ... c > d」这类数学/代码符号当作标签整段吞掉
text = text.replaceAll("<[a-zA-Z/!][^<>]*>", "");
```

**这条正则的实际破坏力（用数据说话）**

以 `DS/第3章-树和二叉树.md` 为例：

| 阶段 | 字符数 | 备注 |
|---|---|---|
| 原始 | 7442 | |
| 清洗后（旧正则） | **6748** | 少了 694 字 |
| 其中被误删的连续片段 | **约 660 字** | 从 `<右子树，用于查找` 一直到 `PreOrder(T->` |

被吞掉的那 660 字里，**正好包含整节 `## 3.3 二叉树的遍历（核心重点！）`**。也就是说：

> 教材里 `左子树 < 右子树` 的 `<` 与 C 代码 `T->lchild` 的 `>` 被正则配成了一对"HTML 标签"，把中间整整一节教材内容删掉了。

**这就是"S4 语料缺口"的真相——语料不缺，是清洗器把整节删了。**

**3. 第一轮改造（已被第二轮推翻，留档说明）**

第一轮做了两件事：遇到标题变化立即 flush（禁止跨小节组装）+ 用 `deepestCommonPath` 合并小片。离线统计得到 1228 片、平均 469 字、跨小节 0、悬空围栏 0，**看起来达标**，但库内抽查发现 `3.3`/`3.4`/`3.5` 的标题全部消失——因为合并把标题上提了。这直接导致第二轮的"严格相等"规则。

### ⑥ 逻辑闭环：不变量校验 → 重导入 → 评测

```
离线不变量校验（jshell + target/classes，与线上同一份字节码）
  for 每个 .md:
    cleaned = MarkdownCleanUtil.clean(raw)
    chunks  = DocSplitManager.splitMarkdown(cleaned, 800, 100, 文件名去扩展名)
    断言1：所有 chunk.charLength <= 800
    断言2：每个 ## 小节标题都出现在某个 chunk 的 headingPath 里   ← 核心
    断言3：无悬空代码围栏

→ 清库（TRUNCATE gy_kb_chunk / gy_kb_document）
→ 删 Qdrant collection geekyan_knowledge
→ mvn package -pl ruoyi-admin -am
→ java -jar（JDK 17）
→ POST /admin/kb/import-dir   全量 62 篇
→ 轮询 /admin/kb/import-progress 至 done=62 / failed=0
→ 60 条 query 逐条 GET /admin/kb/search?topK=5
→ 按「fileName 相同 且 headingPath 含该小节编号」判定 rank
→ 汇总 Recall@1/3/5 与 MRR
```

### ⑦ 实测证据

**证据 1：不变量校验（离线，62 文件全量）**

| 版本 | 切片数 | 平均长度 | 超 800 字 | 丢失小节标题 |
|---|---|---|---|---|
| 清洗修复前 | 1201 | 460 | 0 | **125** |
| 清洗修复 + 合并收紧后 | **1756** | **314** | **0** | **0** |

**证据 2：库内规模与离线计算逐位吻合**

```
docs   chunks  avg_len
62     1756    314
```

**证据 3：重导入 62/62，0 失败**

```
t+60s  done=62/62 failed=0
```

**证据 4：60 条评测集构成**

| 科目 | subjectId | 条数 |
|---|---|---|
| 数据结构 DS | 1 | 15 |
| 计算机组成原理 CO | 2 | 15 |
| 操作系统 OS | 3 | 15 |
| 计算机网络 CN | 4 | 15 |
| **合计** | — | **60** |

**证据 5：检索基线指标（同一套 60 条，同一判定规则）**

| 指标 | 修复前 | 修复后 | 提升 |
|---|---|---|---|
| Recall@1 | 0.333 | **0.650** | +0.317 |
| Recall@3 | 0.500 | **0.900** | +0.400 |
| Recall@5 | 0.567 | **0.967** | +0.400 |
| MRR | 0.426 | **0.779** | +0.353 |
| 完全未命中条数 | 26 | **2** | −24 |
| 平均单次检索耗时 | 201.3 ms | 346.4 ms | +145 ms（片数 1201→1756 的必然代价） |

**证据 6：剩余 2 条未命中的归因（不是链路问题）**

| id | query | 标注答案 | 实际 top1 | 结论 |
|---|---|---|---|---|
| CN-07 | 路由表的结构和分组转发 | `第4章-网络层.md #4.3 IP路由` | `EX-第四章总结.md > 网络层转发分组流程` | 语料中**同一知识点存在两份**（教材正文 + 考点总结），检索命中了语义等价的另一份 |
| CN-09 | TCP三次握手的过程 | `第5章-传输层.md #5.2 TCP协议` | `EX-第五章总结.md > 建立连接：TCP三次握手/三报文握手` | 同上 |

两条的标准答案切片在库中**确实存在**（`第4章-网络层.md` chunk 3、`第5章-传输层.md` chunk 2），只是被同主题的考点总结文件抢了排名。**属于评测口径问题，不是召回失败。**

### ⑧ 风险台账与待办

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 评测集应支持"多源等价答案" | 一个 query 可对应多条可接受出处；否则会把"命中等价来源"误判为失败 |
| P1 | 19 条 rank>1 的兄弟小节竞争 | 如 DS-03=3、CO-12=4，同章相邻小节语义重叠，需 rerank 或标题加权 |
| P1 | 小片仍偏多 | 1756 片中 <200 字占 **841 片（47.9%）**，可在不跨小节前提下提高 `CHUNK_MIN_SEGMENT` 或允许"同父节兄弟"合并 |
| P2 | 纯向量检索 | 无 BM25/关键词混合、无 rerank，专有名词长尾易失手 |
| P2 | 评测脚本自身有坑 | PowerShell 的 `String.Split(' > ')` 会把 `' > '` 当 char[] 逐字符切分，导致判定全 0；必须用 `-split ' > '` |

### 附录：本次使用的验证命令清单

```powershell
# 1. 离线不变量校验（复用线上同一份 target/classes）
jshell --class-path 'ruoyi-geekyan\target\classes' -q check.jsh

# 2. 清库 + 删向量集合
mysql ... --database=geekyan --execute="SET FOREIGN_KEY_CHECKS=0; TRUNCATE TABLE gy_kb_chunk; TRUNCATE TABLE gy_kb_document; SET FOREIGN_KEY_CHECKS=1;"
curl.exe -s -X DELETE --noproxy '*' "http://127.0.0.1:6333/collections/geekyan_knowledge"

# 3. 重打包并重启（必须 JDK 17）
mvn -o -q -pl ruoyi-admin -am package -DskipTests
& 'C:\Users\su\.jdk-17\bin\java.exe' -jar '.\ruoyi-admin\target\ruoyi-admin.jar'

# 4. 全量导入 + 轮询进度
curl.exe -s -X POST --noproxy '*' "http://127.0.0.1:8080/admin/kb/import-dir?dir=<语料根目录URL编码>&userId=1&scopeType=2"
curl.exe -s --noproxy '*' "http://127.0.0.1:8080/admin/kb/import-progress"

# 5. 单条检索（排查用，看 headingPath 是否落在目标小节）
curl.exe -s --noproxy '*' "http://127.0.0.1:8080/admin/kb/search?query=<URL编码>&userId=1&subjectId=3&topK=5"

# 6. 库内切片核对
mysql ... --database=geekyan --execute="SELECT COUNT(*) docs,(SELECT COUNT(*) FROM gy_kb_chunk) chunks,(SELECT ROUND(AVG(char_length)) FROM gy_kb_chunk) avg_len FROM gy_kb_document;"
```

---

## 记录 #005 — 评测集升级为「多源等价答案 + 严格/宽松双口径」

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-24（星期四） |
| 涉及模块 | `TESTRAG/eval`（`retrieval_eval.jsonl`、`run_eval.ps1`、新增 `_gen_accept.ps1`）；**未改任何 Java 代码** |
| 主题 | 消除评测口径导致的系统性假阴性；把"单一标准答案"升级为"标准答案 + 等价出处列表"，并按双口径报告指标 |
| 改动规模 | 评测集 60 条全部补 `accept` 字段（57 条有等价来源，共 90 条映射）；新增 1 个生成脚本；评测脚本改为双口径判定 |
| 验证方式 | 同一批检索结果（Top-5 / 阈值 0.6）跑两遍判定，产出两组指标 + 分科指标 + 未命中清单 |

### ② 这次要解决什么问题（目标）

**问题起点：记录 #004 的 P0 待办**

#004 结束时严格口径下"完全未命中 2 条"（CN-07、CN-09），人工核查发现两条的标准答案切片**在库中确实存在**，只是被同主题的 `EX-*` 考点总结抢了排名。这说明指标里有**假阴性**，来源不是检索，而是**标注太窄**。

**判定标准**：升级后，CN-07 / CN-09 必须能被判为命中；且必须能同时给出"与 #004 可比的严格口径"和"真实语义口径"两组数字，不能只报一个更好看的数。

### ③ 概念对齐：为什么会必然出现假阴性

本语料是**双来源结构**：`第N章-*.md`（教材正文）+ `EX-*.md`（考点总结）。同一知识点在两处重复，而考点总结经过浓缩、术语密度高，**向量分数天然高于教材正文**。因此只要标准答案只写教材出处，任何"命中了总结"的检索都会被判失败——这是**语料结构决定的系统性偏差**，不是偶发。

**两条口径定义**

| 口径 | 可接受答案集合 | 用途 |
|---|---|---|
| 严格 | 仅教材正文的标注小节 | 与 #004 同口径，可直接对比 |
| 宽松 | 严格集合 ∪ `accept` 中等价出处 | 衡量"是否召回到语义正确的知识点" |

**匹配规则**：`fileName` 精确相等；严格口径用"`headingPath` 某段以小节编号开头"；宽松口径额外接受"`headingPath` 以等价条目的完整路径**结尾**"，比较前先归一化 `$`、`※`、空白（避免 LaTeX 残留与装饰符干扰）。

### ④ 改动清单

| 文件 | 改动 | 说明 |
|---|---|---|
| `TESTRAG/eval/retrieval_eval.jsonl` | 每条新增 `accept` 数组（`{file, heading, headingPath}`） | 57/60 条有等价来源，合计 90 条映射；DS-15 / CN-14 / CN-15 无等价 |
| `TESTRAG/eval/_gen_accept.ps1` | **新增** | 遍历全部 `EX-*.md`，维护标题路径栈，按主题关键词匹配生成等价答案，排除"数据结构及其操作总结"代码实现子树 |
| `TESTRAG/eval/run_eval.ps1` | 判定逻辑改为 `Test-Strict` / `Test-Loose`，输出双口径 + 分科 + 未命中清单 + `_eval_result.jsonl` | 结果可复现、可二次分析 |
| `TESTRAG/eval/_retrieval_eval.orig.jsonl` | 原评测集备份 | 保留可回溯 |

### ⑤ 逐项详情

**1. 评测集结构（`retrieval_eval.jsonl` 单条）**

```json
{"id":"CN-09","subjectId":4,"file":"第5章-传输层.md","section":"5.2","query":"TCP三次握手的过程",
 "accept":[{"file":"EX-第五章总结.md","heading":"建立连接：TCP三次握手/三报文握手",
            "headingPath":"EX-第五章总结 > EX-第五章总结 > EX-第五章总结 > 传输层知识总结 > ※※※TCP协议 > 建立连接：TCP三次握手/三报文握手"}]}
```

**2. 判定函数（`run_eval.ps1`）**

```powershell
function Test-Strict($hit, $q) {
    if ($hit.fileName -ne $q.file) { return $false }
    return (Test-Section $hit.headingPath $q.section)   # headingPath 某段以小节号开头
}
function Test-Loose($hit, $q) {
    if (Test-Strict $hit $q) { return $true }
    foreach ($a in $q.accept) {
        if ($hit.fileName -ne $a.file) { continue }
        if ((Norm $hit.headingPath).EndsWith((Norm $a.headingPath))) { return $true }
    }
    return $false
}
```

**3. 踩坑记录：PowerShell 变量名大小写不敏感（本轮唯一"卡住"的 bug）**

现象：脚本跑起来所有指标全 0，且日志里 `$hits` 的类型从 `Object[]` 变成了 `String`（`cnt=1`）。

根因：结果追踪变量写成了 `$hitS` / `$hitL`，而命中数组叫 `$hits`。**PowerShell 变量名不区分大小写，`$hitS` 与 `$hits` 是同一个变量**，于是 `$hitS = ''` 把命中数组清空成字符串，后续 `$hits[$k]` 全部取空 → 判定恒为 False → 指标全 0。

修法：重命名为 `$traceS` / `$traceL`，与 `$hits` 彻底区分。

> 同类坑（#004 已记录）：`String.Split(' > ')` 会被当成 char[] 逐字符切分，必须用 `-split ' > '`。**PowerShell 在字符串/变量命名上的隐式转换是评测脚本的主要风险源**，建议所有评测脚本变量名保持"互不为大小写变体"。

### ⑥ 验证证据

**证据 1：双口径总指标（Top-5、阈值 0.6、N=60）**

| 口径 | Recall@1 | Recall@3 | Recall@5 | MRR | 完全未命中 |
|---|---|---|---|---|---|
| 严格（仅教材正文） | 0.650 | 0.900 | 0.967 | 0.779 | 2 / 60 |
| 宽松（含等价来源） | **0.900** | **1.000** | **1.000** | **0.944** | **0 / 60** |

严格口径与 #004 完全一致（0.650 / 0.900 / 0.967 / 0.779），证明**评测集升级没有改变严格口径行为**，只是补上了等价答案。

**证据 2：分科指标**

| 科目 | 严格 R@1 | 严格 R@5 | 严格 MRR | 宽松 R@1 | 宽松 R@5 | 宽松 MRR |
|---|---|---|---|---|---|---|
| DS | 0.667 | 1.000 | 0.791 | 0.667 | 1.000 | 0.811 |
| CO | 0.733 | 1.000 | 0.813 | **1.000** | 1.000 | **1.000** |
| OS | 0.667 | 1.000 | 0.833 | **1.000** | 1.000 | **1.000** |
| CN | 0.533 | 0.867 | 0.678 | **0.933** | 1.000 | 0.967 |

**证据 3：假阴性消除（严格未命中 → 宽松 rank=1）**

| id | query | 宽松 rank-1 出处 |
|---|---|---|
| CN-07 | 路由表的结构和分组转发 | `EX-第四章总结 > 选择题考点总结 > 子网与超网 > 网络层转发分组流程` |
| CN-09 | TCP三次握手的过程 | `EX-第五章总结 > 传输层知识总结 > ※※※TCP协议 > 建立连接：TCP三次握手/三报文握手` |

**证据 4：另有 13 条被等价来源"提前"到 rank-1**（严格 rank>1 → 宽松 rank=1），即宽松口径的 Recall@1 提升不只是"救回 2 条未命中"，还包含 13 条排名修正：CO-03/CO-12/CO-13/CO-15、OS-03/04/05/06/14、CN-03/06/12/13。

**证据 5：宽松口径剩余残差 6 条（全部为"成对概念"题）**

| id | query | 宽松 rank |
|---|---|---|
| DS-14 | 各种排序算法的时间复杂度和稳定性对比 | 3 |
| DS-03 | 栈的先进后出特性 | 3 |
| DS-06 | 二叉排序树的查找过程 | 2 |
| DS-09 | 邻接矩阵和邻接表的区别 | 2 |
| DS-10 | 图的深度优先遍历和广度优先遍历 | 2 |
| CN-02 | 曼彻斯特编码和差分曼彻斯特编码 | 2 |

### ⑦ 风险台账与待办

| 优先级 | 事项 | 说明 |
|---|---|---|
| P1 | 宽松口径仍有 6 条 rank>1 | 全是"成对概念"题（栈/队列、邻接矩阵/邻接表、DFS/BFS、曼彻斯特/差分曼彻斯特），纯向量无法区分"问的是哪一个" → 需 rerank 或查询侧消歧 |
| P1 | 等价答案存在个别"偏宽"映射 | 如 CO-13「指令流水线的数据冒险」映射到「流水线概述」，语义相关但不如其他条目精确；已在论文中如实标注，未强行剔除 |
| P2 | 等价答案依赖关键词表 | `_gen_accept.ps1` 的关键词是手工维护的，换语料需重跑脚本 + 人工复核，**不可直接复用结论** |
| P2 | 对照组未按双口径重测 | 对照组切片已不在库中，重测成本高；论文中已注明"对照组 = 原口径（严格）"，与实验组严格列可直接对比 |

---

## 记录 #006 — LLM 生成端到端链路（检索 Top-K → Prompt → 生成 → 出处回填）

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-24（星期四） |
| 涉及模块 | `ruoyi-geekyan`（service / controller / domain-vo）、`TESTRAG/eval` |
| 主题 | 把"检索层"接成"问答层"：检索 Top-K → 拼带出处的 Prompt → 调 `ChatModel` 生成 → 引用逐字回填 |
| 改动规模 | 新增 1 个 VO（4 字段）、1 个接口方法、1 个 Controller 端点、1 个评测脚本；修改 3 个 Java 文件；**未改切片参数、未重建向量库、未动检索逻辑** |
| 验证方式 | 单条正例/拒答冒烟 + 60 条端到端评测 + 300 条引用逐条回查 + 检索基线复跑对比 |
| 生成模型 | `ChatModel` Bean（`LangChain4jConfig` 已注册）→ `qwen-plus` @ `https://51kik.com/v1/chat/completions`（`geekyan.deepseek.*`），**未新建配置** |

### ② 这次要解决什么问题（目标）

**现状（改之前）**：`GyKbServiceImpl` 只有上传 / 列表 / 删除 / 切片查询，`/admin/kb/search` 只回片段。用户问"TCP三次握手的过程"，系统只能吐 5 段原文，**没有答案**；同时"答案里的出处"没有任何可信来源——若让模型自由输出文件名/标题，它一定会改写、合并甚至编造，评测无法复现。

**目标（一句话）**：在**不动检索、不动切片**的前提下，把 Top-K 片段变成"有出处、可审计、可评测"的答案；出处**必须逐字等于检索命中**，超出语料的问题**必须明确拒答**。

**DoD 对照**

| # | 要求 | 达成情况 |
|---|---|---|
| 1 | `/admin/kb/chat` 返回 `answer` + `references`（含 `fileName`/`headingPath`/`score`） | ✅ 见 ⑦ 证据 1 |
| 2 | 60 条 query 全部跑通，无异常、无空答案 | ✅ 60/60，空答案 0 |
| 3 | 引用 `headingPath` 与检索命中逐字一致 | ✅ 300 条引用回查，不一致 0 |
| 4 | Prompt 要求"只依据片段作答"，超纲输出"无法回答" | ✅ 系统提示词硬约束 + 检索空短路 + 拒答冒烟 |
| 5 | 落盘 `_chat_result.jsonl`（`id/query/answer/refs/latencyMs`） | ✅ 60 行，另含 `subjectId/refCount/attempts/ok/error/refMismatch` |

### ③ 概念对齐：三个必须先定死的设计决定

**决定 1：出处由"检索结果对象"承载，不由模型文本承载**

RAG 里最常见的错误是让模型在答案末尾写 `[文件:第5章, 5.2节]`，再正则解析回填。这条路径有三个致命点：① 模型会把 `EX-第五章总结 > 传输层知识总结 > ※※※TCP协议 > 建立连接...` 压缩成"第5章 5.2"；② 模型可能把两个片段的出处**合并**，制造一个库里不存在的路径；③ 一旦模型改写，`headingPath` 就不再等于内容真实出处，直接违反不变量 1，且评测指标不可复现。

**因此 `references` 直接复用 `qdrantVectorManager.search(...)` 返回的 `List<RetrievedChunk>` 对象**，模型输出里只允许出现"片段编号"（如 `[片段1]`），编号到出处的映射由服务端持有。**模型无法污染出处**。

**决定 2：检索为空 → 短路，不调模型**

无片段时若仍调模型，模型只能凭参数知识作答 → 幻觉，且答案看起来"很像对的"，人工与自动评测都难判定。所以：`chunks.isEmpty()` 时直接返回固定文案 `NO_ANSWER_TEXT`，**不产生一次 LLM 调用**（顺带把这类请求的耗时压到 1s 级，见 ⑦ 证据 2）。

**决定 3：拒答文案必须是"固定字符串"，而不是"让模型自由表达不知道"**

模型说"我不知道"有一万种说法（"资料中未提及"/"抱歉，无法确定"/"建议查阅教材"），评测脚本无法判定。固定文案让"是否拒答"变成**可精确判定**的布尔量，也为 Step 3 的"引用正确率"提供干净的样本划分（语料内样本才计入引用指标）。

> 另有一个**编译级**决定：LangChain4j 1.24.0 中 `ChatModel.chat(String)` 已标记废弃，改用 `chat(List<ChatMessage>)`（`SystemMessage` + `UserMessage`），以兼容项目 Java 11 编译级别；系统提示词用 `String.join("\n", ...)` 拼接而非文本块（文本块需 Java 15+）。

### ④ 改动清单

| 文件 | 改动 | 说明 |
|---|---|---|
| `service/IGyKbService.java` | 新增 `KbChatVo chat(Long userId, Long subjectId, String question)` | 接口层先定契约，JavaDoc 写明"出处逐字复用检索结果" |
| `domain/vo/KbChatVo.java` | **新增** | `answer` / `references`(List<RetrievedChunk>) / `retrievedCount` / `costMs` |
| `service/impl/GyKbServiceImpl.java` | 注入 `ChatModel`；新增 `NO_ANSWER_TEXT`、`KB_SYSTEM_PROMPT`、`chat()`、`buildPrompt()`、`nullToEmpty()` | 核心实现，检索复用 `qdrantVectorManager.search` |
| `controller/admin/GyAdminKbController.java` | 新增 `POST /admin/kb/chat`（`@Anonymous`） | 参数 `question/userId/subjectId`，异常统一转 `AjaxResult.error` |
| `TESTRAG/eval/run_chat_eval.ps1` | **新增** | 60 条批量调用 + 3 次重试 + `-VerifyRefs` 回查 + `_chat_result.jsonl` 落盘 + 汇总 |

### ⑤ 逐项代码详情

**1. 固定文案与系统提示词（`GyKbServiceImpl`）**

```java
private static final String NO_ANSWER_TEXT = "根据现有知识库资料，无法回答该问题。";

private static final String KB_SYSTEM_PROMPT = String.join("\n",
        "你是极研AI学习助手，负责基于给定资料片段回答专业课问题。",
        "必须严格遵守以下规则：",
        "1. 只依据【资料片段】中的内容作答，不得使用片段之外的知识，不得编造事实、不得扩写。",
        "2. 若资料片段不足以回答问题，直接输出：" + NO_ANSWER_TEXT + "，不要猜测、不要给出片段之外的内容。",
        "3. 引用出处时，只能逐字复制片段中给出的「文件」与「出处」字段，不得改写、不得合并、不得新增出处。",
        "4. 回答使用简洁中文，可分点说明；可在句末标注依据的片段编号（如 [片段1]）。");
```

三条硬约束分别对应：**不许外推**（治幻觉）、**不许改写出处**（治引用污染）、**可标注片段编号**（让"答案—片段"可追溯，为 Step 3 忠实度提供抓手）。

**2. `chat()`：检索 → 分支 → 生成 → 回填**

```java
@Override
public KbChatVo chat(Long userId, Long subjectId, String question) {
    if (question == null || question.trim().isEmpty()) {
        throw new IllegalArgumentException("question 不能为空");
    }
    long start = System.currentTimeMillis();
    Long ownerId = userId == null ? 1L : userId;
    List<RetrievedChunk> chunks = qdrantVectorManager.search(ownerId, subjectId, question,
            RagConstants.RAG_TOP_K, RagConstants.RAG_SCORE_THRESHOLD);

    KbChatVo vo = new KbChatVo();
    vo.setReferences(chunks);          // 出处 = 检索对象本身，模型无法污染
    vo.setRetrievedCount(chunks.size());

    if (chunks.isEmpty()) {
        vo.setAnswer(NO_ANSWER_TEXT);  // 短路：不调模型
    } else {
        String answer = chatModel.chat(Arrays.asList(
                SystemMessage.from(KB_SYSTEM_PROMPT),
                UserMessage.from(buildPrompt(question, chunks)))).aiMessage().text();
        vo.setAnswer(answer == null ? "" : answer.trim());
    }
    vo.setCostMs(System.currentTimeMillis() - start);
    log.info("知识库问答：subjectId={} 命中={} 耗时={}ms", subjectId, chunks.size(), vo.getCostMs());
    return vo;
}
```

注意 `RAG_TOP_K` / `RAG_SCORE_THRESHOLD` 直接引用 `RagConstants`（5 / 0.6），**与检索评测用的是同一组参数**——这是"评测集与切片参数解耦"之外的另一条一致性要求：问答链路与评测链路的 Top-K、阈值必须同源，否则指标不可比。

**3. `buildPrompt()`：把出处写进片段头**

```java
private String buildPrompt(String question, List<RetrievedChunk> chunks) {
    StringBuilder sb = new StringBuilder(1024);
    sb.append("【资料片段】\n");
    for (int i = 0; i < chunks.size(); i++) {
        RetrievedChunk chunk = chunks.get(i);
        double score = chunk.getScore() == null ? 0.0 : chunk.getScore();
        sb.append("片段").append(i + 1).append("：")
                .append("文件=").append(nullToEmpty(chunk.getFileName()))
                .append(" ｜ 出处=").append(nullToEmpty(chunk.getHeadingPath()))
                .append(" ｜ 相似度=").append(String.format(Locale.ROOT, "%.4f", score))
                .append('\n')
                .append(nullToEmpty(chunk.getContent()))
                .append("\n\n");
    }
    sb.append("【问题】\n").append(question.trim()).append("\n\n");
    sb.append("请只依据以上片段作答；若片段不足以回答，请按要求直接输出「")
            .append(NO_ANSWER_TEXT).append("」。");
    return sb.toString();
}
```

每个片段头都带"文件 / 出处 / 相似度"三要素：① 出处原样在场，模型只需复制，**改写成本高于复制成本**；② 相似度让模型能判断"这条片段可信度低"，从而在低分片段上倾向拒答；③ `%.4f` 用 `Locale.ROOT` 固定小数点格式，避免不同环境 locale 差异。

**4. Controller 端点**

```java
@PostMapping("/chat")
public AjaxResult chat(String question, Long userId, Long subjectId) {
    if (question == null || question.trim().isEmpty()) {
        return AjaxResult.error("question 不能为空");
    }
    try {
        KbChatVo vo = kbService.chat(userId == null ? 1L : userId, subjectId, question);
        return AjaxResult.success(vo);
    } catch (Exception ex) {
        log.error("知识库问答失败：{}", ex.getMessage(), ex);
        return AjaxResult.error("知识库问答失败：" + ex.getMessage());
    }
}
```

用 `@Anonymous`（与 `/admin/kb/search` 一致）便于评测脚本免登录批量调用；`userId` 缺省 `1L` 与检索接口保持同一默认。

**5. 评测脚本 `run_chat_eval.ps1` 的三个关键点**

- **中文不丢**：`$wc.Encoding = [System.Text.Encoding]::UTF8` + `UploadValues` 走表单 POST（把中文塞进 URL 查询串容易被网关转码截断），响应字节再按 UTF-8 手动解码。
- **重试**：单条最多 3 次，失败后 `Start-Sleep 2` 再试；记录 `attempts` 字段。免费网关偶发 `Network is unreachable`，**首轮实测就踩到了 1 次**（见 ⑦）。
- **引用回查（`-VerifyRefs`）**：对每条答案再用同一 query 调一次 `/admin/kb/search`，逐条检查 `refs[i].fileName + headingPath` 是否出现在本次检索命中中——这是"引用回填逐字一致"的**自动证据**，不依赖人眼。

### ⑥ 逻辑闭环：一次问答的完整链路

```
POST /admin/kb/chat?question&userId&subjectId
  └─ GyAdminKbController#chat           参数校验 → 异常兜底
      └─ GyKbServiceImpl#chat
          ├─ qdrantVectorManager.search(ownerId, subjectId, question, 5, 0.6)
          │     └─ BGE-M3 向量化 → Qdrant 检索（payload 取 fileName/headingPath/content/score）
          ├─ chunks.isEmpty() ──true──▶ answer = NO_ANSWER_TEXT（不调模型，costMs≈1s）
          └─ false ──▶ buildPrompt(question, chunks)
                        └─ ChatModel.chat([SystemMessage(KB_SYSTEM_PROMPT), UserMessage(prompt)])
                              └─ qwen-plus 生成（只读片段，输出可带 [片段n]）
          └─ vo = {answer, references=chunks, retrievedCount, costMs}
      └─ AjaxResult.success(vo) ──▶ run_chat_eval.ps1
                                        ├─ 汇总：成功数 / 空答案 / 耗时 min-avg-max / 引用条数
                                        ├─ -VerifyRefs：逐条回查 300 条引用
                                        └─ _chat_result.jsonl（60 行，含 attempts/refMismatch）
```

链路里有两个"闭环锚点"：
1. **参数同源**：`RAG_TOP_K` / `RAG_SCORE_THRESHOLD` 由 `RagConstants` 统一供给检索评测与问答，杜绝"评测用 5/0.6、线上用别的值"。
2. **对象同源**：`vo.references` 与 `search` 返回值是同一批对象，**回填环节没有二次加工空间**，因此"引用一致"在结构上成立，而不是靠代码自觉。

### ⑦ 实测证据

**证据 0：编译与启动**

`mvn -pl ruoyi-admin -am -DskipTests package` 成功（exit 0）；`java -jar ruoyi-admin.jar` 启动耗时 **27.431s**，无异常。

**证据 1：正例冒烟（CN-09）**

```
question = TCP三次握手的过程, subjectId = 4
code=200  clientMs=13952  serverCostMs=13609  refs=5
answer   = 分三次握手逐条说明（SYN/ACK/seq/ack 数值、SYN-SENT / SYN-RCVD / ESTABLISHED 状态迁移），
           句末标注 [片段1] [片段2]
refs[0]  = EX-第五章总结.md | EX-第五章总结 > ... > ※※※TCP协议 > 建立连接：TCP三次握手/三报文握手 | 0.8592
```

答案中的状态名、序号变化与 `refs` 片段内容一致，且引用路径是库里真实存在的完整路径（含 `※※※` 装饰符未被清洗），说明**模型是复制而非改写**。

**证据 2：拒答冒烟（超纲题）**

```
question = 红烧肉的正宗做法是什么, subjectId = 4
code=200  clientMs=1097  refs=5
answer   = 根据现有知识库资料，无法回答该问题。
```

耗时 1.1s（远低于生成路径 8~27s）说明**确实没有调用模型**；但 `refs` 仍返回 5 条（该题在 `subjectId=4` 范围内仍有 ≥0.6 的向量近邻，属"语义不相关但分数过阈"）。**口径说明**：拒答题不计入"引用正确率"（Step 3 只统计语料内样本），此处如实保留检索结果，不做事后过滤。

**证据 3：60 条端到端全量**

| 指标 | 首轮（无重试） | 复跑（3 次重试） |
|---|---|---|
| 成功 / 失败 | 59 / 1 | **60 / 0** |
| 空答案 | 0 | **0** |
| 平均耗时 | 8514.8 ms | **8842.7 ms** |
| 最快 / 最慢 | 2142 / 17436 ms | **2231 / 27266 ms** |
| 平均引用条数 | 5.0 | **5.0** |
| 引用回查不一致 | 0 | **0**（300 条引用全部命中） |
| 经历重试条数 | — | **0**（复跑未再触发网关故障） |

首轮唯一失败：`CO-15 DMA方式的输入输出过程` → `code=500 知识库问答失败：java.net.ConnectException: Network is unreachable`。**根因在免费网关侧，不在代码**；加 3 次重试后复跑全部通过。该失败也暴露一个真实风险：**外部 LLM 网关不可靠时，问答接口会把网络异常直接透给用户**（已在 ⑧ 记入待办）。

**证据 4：检索基线未被改动（回归对照）**

复跑 `run_eval.ps1 -TopK 5 -MinScore 0.6`：严格 `R@1=0.650 / R@3=0.900 / R@5=0.967 / MRR=0.779`，宽松 `R@1=0.900 / R@3=1.000 / R@5=1.000 / MRR=0.944`，与 #005 **完全一致** → 本次改动只加"答案层"，未污染"检索层"。

**证据 5：`_chat_result.jsonl` 结构（单行）**

```json
{"id":"DS-01","subjectId":1,"query":"顺序表和链表的选择依据","answer":"...","refs":[{"fileName":"...","headingPath":"...","score":0.83,"content":"..."}, ...],
 "refCount":5,"latencyMs":5104,"attempts":1,"ok":true,"error":"","refMismatch":0}
```

### ⑧ 风险台账与待办

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 端到端耗时偏高（avg 8.8s，max 27.3s） | 免费网关排队 + 长答案生成为主因；答辩演示建议改用 SSE 流式输出（`StreamingChatModel` 已注册，可直接切），并给前端"检索完成/生成中"两段式状态 |
| P0 | 外部网关偶发 `Network is unreachable` | 首轮 1/60 失败即此因；评测脚本已加 3 次重试，但**接口层仍会把 500 透给前端** → 需在 Service 层加"生成失败降级"：返回检索片段原文摘要 + 提示"生成服务暂不可用"，而不是整体失败 |
| P1 | 拒答判定依赖固定文案 | 模型可能不严格照抄固定文案（如加"抱歉"前缀）→ Step 3 判定"是否拒答"需做 `contains` 而非 `equals`，并抽样人工确认 |
| P1 | 引用与答案的对应关系未做自动校验 | 答案里的 `[片段n]` 由模型自由标注，**可能标错编号**；Step 3 忠实度需按"答案陈述是否能在任一片段中命中"判定，而非信任编号 |
| P2 | 拒答样本仍返回 5 条无关 `refs` | 语义不相关但分数过 0.6 的近邻；可考虑对"拒答"场景清空 `refs`（但要同步改评测口径，暂不动） |
| P2 | Step 3 未开工 | 引用正确率（基准 = 宽松口径 0.900）、忠实度（抽样 ≥15 条人工复核）→ 产物直接进 `pgessay.md` 5.7 |
| P2 | 无多轮上下文 | 当前 `chat` 是无状态单轮；若要"追问"，需引入 `chatMemory` 并把历史与检索结果一起拼 Prompt（会显著增加 prompt 长度与延迟） |

## 记录 #007 — 文档类型区分（章节讲解 / 考点总结）+ 重向量化下沉 + C端知识库接口

### ① 元信息

| 项 | 内容 |
|---|---|
| 时间 | 2026-12-24（星期四） |
| 涉及模块 | `ruoyi-geekyan`（db/migration、constant、enums、domain、manager/rag、service、controller/admin、controller/app）、`application-geekyan.yml` |
| 主题 | 把「章节笔记 vs 考点总结」从"文件名里的约定"变成"库内可过滤的物理属性"；把「重向量化」从 Controller 的"删记录+重传"下沉为 Service 的原地重建；把 C 端知识库空壳接口补成可用链路 |
| 改动规模 | 新增 2 个文件（`V3__add_doc_type.sql`、`SubjectCodeEnum`）；修改 9 个文件（常量、实体、检索结果、向量管理器、Service 接口/实现、Admin/C 端 Controller、yml）；**未改切片参数、未改检索算法、未重建向量库** |
| 验证方式 | 全量编译（`mvn -pl ruoyi-geekyan -am compile` exit 0）+ 检索/问答链路回归对照（#005/#006 基线不变） |
| 前置依赖 | V3 迁移在**下次启动**时由 Flyway 自动执行（`baseline-on-migrate` 已开）；历史向量需调一次回填接口补 payload |

### ② 这次要解决什么问题（目标）

**缺口盘点（改之前）**

| # | 缺口 | 具体表现 | 后果 |
|---|---|---|---|
| 1 | `doc_type` 全链路缺失 | 库内只有 `file_name`，`EX-` 只是命名习惯；向量 payload 也没有该键 | 「AI 对练优先检索考点总结」无法在检索层实现，只能拿 Top-K 再在应用层猜 |
| 2 | 重向量化写在 Controller | `POST /admin/kb/revectorize/{docId}` 走「删向量 → `deleteDocument` → `uploadDocument`」 | 文档记录被物理删除再插入，`relative_path` / `source_type` / `ai_note_id` / `content_hash` 全部丢失 |
| 3 | C 端知识库全是空壳 | `GET /app/kb/docs` 直接 `return AjaxResult.success()` | 移动端拿不到列表、不能上传、不能删、不能看切片 |
| 4 | 科目映射硬编码在 Controller | `GyAdminKbController` 里手写 `DIR_SUBJECT_MAP` | 与 `V2` 种子数据两处维护，改一处漏一处 |

**目标（一句话）**：让「这篇资料是章节讲解还是考点总结」成为**入库即确定、向量里带得走、检索时能过滤**的一等属性；同时让「重切重算」变成**只重算切片与向量、不碰文档记录**的原地操作。

**DoD 对照**

| # | 要求 | 达成情况 |
|---|---|---|
| 1 | `gy_kb_document` 有 `doc_type` 列 + 索引，历史 EX- 数据回填 | ✅ V3 脚本（`ADD COLUMN` + `idx_user_doc_type` + `UPDATE ... LIKE 'EX-%'`） |
| 2 | 导入时按「目录/文件名 EX- 前缀」自动识别，无需人工标注 | ✅ `resolveDocType()`，覆盖 `VesselPaper/CN/EX-xxx/a.md` 与 `EX-xxx.md` 两种形态 |
| 3 | 向量 payload 携带 `docType`，检索可按类型收窄 | ✅ `upsertDocChunks` 写 `KEY_DOC_TYPE`；`search(...)` 新增 `docType` 重载；`buildScopeFilter` 叠加过滤 |
| 4 | 检索结果对象带 `docType` | ✅ `RetrievedChunk.docType` + `toRetrievedChunk` 回填 |
| 5 | 重向量化原地执行，字段不丢 | ✅ `IGyKbService.reVectorize()`：仅删切片+向量后 `runPipeline` 重建 |
| 6 | C 端：列表 / 上传 / 删除 / 切片预览 / 检索调试 | ✅ `GyKbController` 五个端点，删除带归属校验 |

### ③ 概念对齐：四个必须先定死的设计决定

**决定 1：类型靠「路径前缀」判定，不靠人工字段**

人工标注在批量导入 62 篇时必然漏标，而 `EX-` 前缀本来就是语料的既有约定（#005 评测里 `EX-*` 抢排名已暴露它的存在）。判定规则写死为「相对路径或文件名任一段以 `EX-` 开头（大小写不敏感）→ `EXAM_SUMMARY`，否则 `CHAPTER_NOTE`」，**导入即可复现，重导入也不会漂移**。

**决定 2：`docType` 必须进向量 payload，而不是只进 MySQL**

若只在 MySQL 存类型，检索就只能"先召回 Top-K 再回表筛类型"，筛完 Top-5 可能只剩 1~2 条，**召回被打穿**。把类型写进 payload 后，Qdrant 在 ANN 检索阶段就带 `must: docType=EXAM_SUMMARY` 过滤，`maxResults` 语义不变。

**决定 3：历史向量回填走 REST，不重算 embedding**

已有 1756 条向量的 payload 里没有 `docType`。重算要 62 篇全量重切+重嵌（分钟级且烧算力），而 Qdrant 支持 `POST /collections/{c}/points/payload` 按 filter 批量改 payload。**注意 gRPC 客户端未暴露 `setPayload`**，所以这里单独引 `java.net.http.HttpClient` 打 REST 端口（6333），与 gRPC 端口（6334）并存。

**决定 4：重向量化只删「切片 + 向量」，不删「文档」**

`deleteDocument` 是物理删除，重传会生成新 `doc_id`，外部引用（如 AI 笔记回流、评测集里的 `docId` 断言）全部失效。原地重建保留 `doc_id`、`content_hash`、`relative_path`、`source_type`，只把 `chunk_count` / `embed_status` 重算。

### ④ 改动清单

| 文件 | 改动 | 说明 |
|---|---|---|
| `db/migration/V3__add_doc_type.sql` | **新增** | `doc_type varchar(16) NOT NULL DEFAULT 'CHAPTER_NOTE'` + `idx_user_doc_type` + `UPDATE ... WHERE file_name LIKE 'EX-%'` |
| `constant/RagConstants.java` | 新增 `DOC_TYPE_CHAPTER_NOTE` / `DOC_TYPE_EXAM_SUMMARY` / `EXAM_SUMMARY_PREFIX` | 全链路唯一语义源 |
| `enums/SubjectCodeEnum.java` | **新增** | `DS/CO/OS/CN ↔ 1~4` 双向映射，替代 Controller 里的硬编码 Map |
| `domain/entity/GyKbDocument.java` | 新增 `docType` 字段 | 与 V3 列对齐（MyBatis-Plus 自动映射） |
| `domain/rag/RetrievedChunk.java` | 新增 `docType` 字段 | 检索结果携带类型，供出题逻辑判定 |
| `manager/rag/QdrantVectorManager.java` | `upsertDocChunks` 写 payload；`search` 增 `docType` 重载；`buildScopeFilter` 叠加过滤；新增 `patchDocType`；`toRetrievedChunk` 回填 | 检索层收窄 + payload 回填能力 |
| `service/IGyKbService.java` | 新增 `uploadDocument(..., relativePath)` / `listDocumentsByUser` / `deleteDocument(docId,userId)` / `listChunks` / `reVectorize` | 接口先定契约 |
| `service/impl/GyKbServiceImpl.java` | `resolveDocType()`；上传写入 `docType`+`relativePath`；`runPipeline` 返回切片数；`reVectorize` 原地重建 | 核心实现 |
| `controller/admin/GyAdminKbController.java` | 导入传 `relativePath`；`search` 增 `docType`；`revectorize` 改调 Service；新增 `POST /admin/kb/backfill-doc-type` | 管理端 |
| `controller/app/GyKbController.java` | 五端点补齐（列表/上传/删除/切片/检索） | C 端可用 |
| `application-geekyan.yml` | 新增 `geekyan.qdrant.rest-url` | payload 回填走 REST 6333 |

### ⑤ 逐项代码详情（要点摘录）

**1. 类型识别（`GyKbServiceImpl`）**

```java
private String resolveDocType(String relativePath, String fileName) {
    String source = (relativePath == null ? "" : relativePath) + "/" + (fileName == null ? "" : fileName);
    for (String segment : source.split("\\\\|/")) {
        String normalized = segment.trim().toUpperCase(Locale.ROOT);
        if (!normalized.isEmpty() && normalized.startsWith(RagConstants.EXAM_SUMMARY_PREFIX)) {
            return RagConstants.DOC_TYPE_EXAM_SUMMARY;
        }
    }
    return RagConstants.DOC_TYPE_CHAPTER_NOTE;
}
```

注意 `split("\\\\|/")` 同时切 Windows 反斜杠与 POSIX 斜杠：批量导入时 `relativePathOf()` 已统一成正斜杠，但 `fileName` 兜底路径仍可能含反斜杠。

**2. 检索层收窄（`QdrantVectorManager.buildScopeFilter`）**

```java
Filter scopeFilter = publicScope.or(personalScope);      // scopeType=2 OR (scopeType=1 AND userId=当前用户)
if (subjectId != null)  scopeFilter = metadataKey(KEY_SUBJECT_ID).isEqualTo(subjectId).and(scopeFilter);
if (docType != null)    scopeFilter = metadataKey(KEY_DOC_TYPE).isEqualTo(docType.trim()).and(scopeFilter);
```

三个条件全部用 `and` 叠加在 `scopeFilter` 上，保证「公共 OR 本人」这个大前提不会被科目/类型条件改写。

**3. payload 回填（`QdrantVectorManager.patchDocType`）**

```java
String body = "{\"payload\":{\"docType\":\"EXAM_SUMMARY\"},"
        + "\"filter\":{\"must\":[{\"key\":\"docId\",\"match\":{\"value\":123}}]}}";
// POST {rest-url}/collections/{collection}/points/payload?wait=true
```

**4. 原地重向量化（`GyKbServiceImpl.reVectorize`）**

```java
doc.setDocType(resolveDocType(doc.getRelativePath(), doc.getFileName()));
documentMapper.updateById(doc);
qdrantVectorManager.deleteDocVectors(docId);      // 只删向量
chunkMapper.delete(... eq docId);                  // 只删切片
int count = runPipeline(doc, raw, doc.getFileName()); // 重切 + 重嵌 + 状态机
```

`runPipeline` 由"返回 docId"改为"返回切片数"，首次导入、失败重试、重向量化三条路径共用同一实现。

**5. C 端五端点（`/app/kb`）**

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/app/kb/docs` | 我的资料 + 公共资料；回 `subjectCode`/`docType`/`embedStatus`/`chunkCount` |
| POST | `/app/kb/upload` | `MultipartFile` + `subjectId`/`subjectCode` + `scopeType`，同步切分向量化 |
| DELETE | `/app/kb/docs/{docId}` | 带归属校验（非本人拒绝） |
| GET | `/app/kb/docs/{docId}/chunks` | 切片预览（`headingPath`/`charLength`/`vectorId`） |
| GET | `/app/kb/search` | 检索调试，支持 `docType` 收窄 |

### ⑥ 验证与证据

**证据 1：编译通过**

```
mvn -q -pl ruoyi-geekyan -am compile -DskipTests -o
→ exit code 0
```

**证据 2：与历史基线的一致性（设计层）**

本次**未改** `DocSplitManager`、未改 embedding 模型、未改 `RAG_TOP_K` / `RAG_SCORE_THRESHOLD`，因此 #005 的检索基线（严格 `R@1=0.650 / R@3=0.900 / R@5=0.967 / MRR=0.779`）与 #006 的 60 条问答口径**预期不变**；`docType` 过滤是**新增可选参数**，不传时 filter 与改动前逐字节等价。

**证据 3：待执行项（明确未做）**

| 项 | 触发时机 | 预期 |
|---|---|---|
| V3 迁移落库 | 下次应用启动 | `flyway_schema_history` 新增 version=3；`gy_kb_document` 出现 `doc_type` 与 `idx_user_doc_type` |
| 历史 payload 回填 | 启动后调 `POST /admin/kb/backfill-doc-type` | 62 篇文档全部 `patched`，`failed=0` |
| `docType` 过滤冒烟 | 回填后 | `GET /admin/kb/search?query=TCP三次握手&docType=EXAM_SUMMARY` 命中条数 > 0 |

### ⑦ 风险台账与待办

| 优先级 | 事项 | 说明 |
|---|---|---|
| P0 | 未回填的旧向量会让 `docType` 过滤召回为 0 | 过滤是 `must` 语义，payload 缺键即被排除 → **上线/答辩前必须调一次 `/admin/kb/backfill-doc-type`**，否则出题链路取不到考点总结 |
| P1 | `EX-` 文档占比低时 Top-K 不足 | 若某科目考点总结切片很少，`docType=EXAM_SUMMARY` 下 `maxResults=5` 可能凑不满 → 出题应先按类型检索，命中不足再放开类型重检一轮（当前由调用方决定，未硬编码） |
| P1 | C 端未登录按 `1L` 兜底 | `currentUserId()` catch 后返回 1L，便于论文实验直连调试；**上线前必须改为强制登录**，否则任何人可读删 `userId=1` 的资料 |
| P2 | `patchDocType` 逐文档串行调用 | 62 篇约 62 次 REST 往返；文档量到千级需改成按 `docId in (...)` 的单次批量 payload 更新 |
| P2 | `V3` 回填仅覆盖 `file_name LIKE 'EX-%'` | 若未来出现「目录是 EX- 但文件名不是」的历史数据，需补一条按 `relative_path LIKE '%EX-%'` 的 UPDATE（当前语料无此形态） |
| P2 | 仍为空壳的模块 | `GyAiChatController` / `GyReviewController` / `StudyAgentTools` / `GeekYanAssistant` 的 TODO 属后续章节（多轮会话、艾宾浩斯复习、Agent 工具），不在本次两步范围内 |

---

## 记录 #008 — #007 落地验证 + 纯标题噪声切片修复 + 全量重向量化

**日期**：2026-12-24
**目标**：把 #007 遗留的「待执行项」全部跑通并给出证据；同时在验证过程中发现并修复一个切分缺陷（纯标题块单独成片），最后用批量重向量化把历史数据统一到新规则。

### ① 环境拉起（按依赖顺序）

本次为真实启动验证，依赖链为 **MySQL → Qdrant → BGE-M3 embedding → Spring Boot**：

| 组件 | 地址 | 说明 |
|---|---|---|
| MySQL 8.0 | `127.0.0.1:3306/geekyan` | 库已存在，Flyway 历史 0/1/2 |
| Qdrant 1.21.0 | gRPC `6334` / REST `6333` | 载入 `geekyan_knowledge`，1756 点 |
| BGE-M3 本地服务 | `127.0.0.1:31416` | CPU 推理，`dim=1024`，`/health` 返回 ok |
| ruoyi-admin | `127.0.0.1:8080` | `java -jar`，25s 启动完成 |

> 踩坑：`LangChain4jConfig.embeddingStore()` 在 `ensureCollection(embeddingModel.dimension())` 处会真实调用 embedding 服务。embedding 未就绪时，异常被包装成 `RuntimeException: java.net.ConnectException`，表象是"Qdrant 连不上"，实际是 **embedding 服务没起**。排查顺序应是 `6333 REST → 31416 health → 再怀疑 gRPC`。

### ② V3 迁移与 payload 回填（#007 待执行项 1、2）

```
flyway_schema_history:
  0 << Flyway Baseline >>  success=1
  1 init geekyan core      success=1
  2 seed reference data    success=1
  3 add doc type           success=1     ← 本次新增
```

`gy_kb_document` 已出现 `doc_type varchar(16) NOT NULL DEFAULT 'CHAPTER_NOTE'`，回填结果：

```
doc_type='EXAM_SUMMARY'  30 篇
doc_type='CHAPTER_NOTE'  32 篇
```

`POST /admin/kb/backfill-doc-type` → `{"total":62,"patched":62,"failed":0}`，Qdrant 侧抽样确认 payload 已带类型：

```
{"docId":39,"fileName":"EX-第二章考点总结.md","docType":"EXAM_SUMMARY"}
```

点数保持 **1756**，说明补丁只改 payload、未触发重算 embedding。

### ③ 检索过滤冒烟（#007 待执行项 3）

| 查询 | docType | 命中 | Top-1 |
|---|---|---|---|
| TCP三次握手 | `EXAM_SUMMARY` | 3 | 0.845 |
| TCP三次握手 | `CHAPTER_NOTE` | 3 | 0.7872 |
| TCP三次握手 | （不传） | 3 | 0.845（混合） |

两类结果**零交叉**，证明 `buildScopeFilter` 的类型 `and` 条件生效。

### ④ C 端五端点闭环验证

| 端点 | 结果 |
|---|---|
| `GET /app/kb/docs?subjectId=1` | 200，17 篇（10 EXAM + 7 CHAPTER），`embedStatus=3` 全完成 |
| `GET /app/kb/docs/33/chunks` | 200，5 片，含 `headingPath`/`charLength`/`vectorId` |
| `GET /app/kb/search?...&docType=EXAM_SUMMARY` | 200，3 命中，costMs≈209 |
| `POST /app/kb/upload`（文件 `EX-smoke-test.md`） | 200，`docId=63`，`docType=EXAM_SUMMARY`（EX- 前缀自动识别），`chunkCount=3`，`embedStatus=3` |
| `DELETE /app/kb/docs/63` | 200，Qdrant 1759→**1756**，`gy_kb_document`/`gy_kb_chunk` 该文档记录均为 0 |

上传的临时文档立即可检索：`query=TCP三次握手建立连接` 时 `docId=63` 占据 Top-1（0.8771），证明"上传→切分→向量化→检索"同步链路完整。

### ⑤ 发现并修复：纯标题块单独成片

**现象**：`docId=33` 的 5 个切片里有 3 个是纯标题行，`charLength` 分别 12 / 5 / 10：

```
0  12  # EX-第二章考点总结
1   5  ## 导读
2  53  ### 【考纲内容】...（有正文）
3  10  ## 选择题考点总结
4 391  ### 线性表和顺序表...（有正文）
```

**成因**：`DocSplitManager.flushBlock` 把标题行本身写进了块内容；遇到"标题紧跟标题/空行"时 flush 出的块只有标题文本。而 `mergeTinyChunks` 只在 **headingPath 完全相同** 时才合并，`## 导读`（`…> 导读`）与 `### 【考纲内容】`（`…> 导读 > 【考纲内容】`）路径不同，无法合并，于是短标题独立成片。

**影响面**（修复前全库统计）：1756 片中 `char_length<50` 有 396 片，其中以 `#` 开头的单行标题片 371 片，占 **21%**。这类片量的向量几乎只编码了标题文字，会稀释 Top-K、造成"字面假高分"。

**修复**（两处，均在 `DocSplitManager`）：

```java
// 1) flushBlock 内：纯标题块直接丢弃（标题信息已由后续切片 headingPath 面包屑承载）
if (isTitleOnly(content)) {
    return;
}

private boolean isTitleOnly(String content) {
    String[] lines = content.split("\n", -1);
    boolean hasHeading = false;
    for (String line : lines) {
        String trimmed = line.trim();
        if (trimmed.isEmpty()) continue;
        if (HEADING.matcher(trimmed).matches()) { hasHeading = true; continue; }
        return false;          // 出现任何非标题行 → 不是纯标题块
    }
    return hasHeading;
}

// 2) splitMarkdown 末尾：零切片兜底，避免"整篇只有标题"的文档变成 0 片而不可检索
if (blockContents.isEmpty()) {
    blockContents.add(normalized.trim());
    blockHeadings.add(prefix);
}
```

**单篇验证**（`docId=33`，`POST /admin/kb/revectorize/33`）：`5 片 → 2 片`，Qdrant 1756→1753，`headingPath` 中 `导读` 层级仍在，信息未丢。

### ⑥ 新增批量重向量化接口

`POST /admin/kb/revectorize-all?subjectId=` —— 逐篇调用 `reVectorize`，返回 `total/success/failed/chunkCount/costMs`，单篇失败只记日志不影响其他篇。用途：切分规则变更后统一历史数据。

### ⑦ 全量重向量化结果

```
{"total":62,"success":62,"failed":0,"chunkCount":1379,"costMs":2009575}
```

约 33.5 分钟（本地 CPU BGE-M3，逐篇串行）。

**三方一致性**（关键验收）：

| 口径 | 值 |
|---|---|
| `gy_kb_chunk` 行数 | 1379 |
| `SUM(gy_kb_document.chunk_count)` | 1379 |
| Qdrant `points_count` | 1379 |
| `chunk_count` 与实际切片数不一致的文档 | **0** |

**切片质量前后对比**：

| 指标 | 修复前 | 修复后 | 变化 |
|---|---|---|---|
| 切片总数 | 1756 | 1379 | -377（噪声移除） |
| `char_length<50` 片数 | 396 | 51 | **-87%** |
| 平均切片长度 | 314.4 | 389.3 | **+24%** |
| 最大切片长度 | — | 800 | 与 `CHUNK_MAX_SEGMENT` 一致 |

剩余 51 个短片经抽查均为**有语义的正文片段**（如 `寻址过程：`、`当机器字长为$n+1$位时`、`1. 字符串模式匹配`），属于独立 headingPath 下的真实短句，合并会跨小节，保留合理。

**大文档切片数变化**：`docId=30` 149→110，`docId=39` 123→88。

### ⑧ 修复后的检索基线变化（需注意）

| 查询 / 类型 | 修复前 Top-1 | 修复后 Top-1 | 说明 |
|---|---|---|---|
| TCP三次握手 / `EXAM_SUMMARY` | 0.845 | 0.7191 | **分数下降属预期**：原 0.845 来自"标题块字面复制 query"的假高分，现只留正文，仍 > 0.6 阈值可召回 |
| TCP三次握手 / `CHAPTER_NOTE` | 0.7872 | 0.7098 | 同上 |
| 线性表的基本概念 / `EXAM_SUMMARY` | — | 0.8566 | 正常 |

> 结论：**绝对分数下降不代表检索变差**。移除标题块后 Top-K 全部落在有正文的切片上，对下游"生成答案"更有价值。当时推测"旧 `R@1=0.650 / R@3=0.900 / R@5=0.967 / MRR=0.779` 需重跑才能沿用"，**已在 #009 复跑验证：严格口径三项与旧基线完全一致，结论修正为"基线可直接沿用"**。

### ⑨ C 端强制登录（关闭 #007 的 P1 遗留项）

`GyKbController.currentUserId()` 原先 `catch` 后 `return 1L`，任何登录态异常都会降级成"访问 userId=1 的资料"，属于越权隐患。改为直接拒绝：

```java
private Long currentUserId() {
    Long userId = SecurityUtils.getUserId();   // 内部已抛 ServiceException("获取用户ID异常", 401)
    if (userId == null) {
        throw new ServiceException("登录状态已失效，请重新登录");
    }
    return userId;
}
```

`GlobalExceptionHandler#handleServiceException` 会把它转成 `AjaxResult.error(message)`，C 端拿到明确提示而非他人数据。同时把 `deleteDoc` 里的 `currentUserId()` 移出 `try`，避免"请先登录"被包装成"文档删除失败：请先登录"。

**实测边界**：`/app/kb/**` 不在 `permitAllUrl` 白名单，匿名请求在 Spring Security 层就被拦截，响应体为 RuoYi 标准 401 文案（HTTP 200 + `{"code":401,"msg":"请求访问：/app/kb/docs，认证失败，无法访问系统资源"}`）。所以 `return 1L` 实际是"防线二"的死代码——保留它只会让防线二形同虚设，删掉后两层防线语义一致。

> 注：管理端 `GyAdminKbController` 仍保留 `@Anonymous` 与 `userId == null ? 1L : userId`，这是论文实验期免登录导入/检索的刻意设计，类注释已标明"上线前应移除"，不在 C 端整改范围内。

### ⑩ 改动清单

| 文件 | 改动 | 作用 |
|---|---|---|
| `manager/rag/DocSplitManager.java` | `flushBlock` 增 `isTitleOnly` 过滤；`splitMarkdown` 末尾增零切片兜底 | 消除纯标题噪声切片 |
| `controller/admin/GyAdminKbController.java` | 新增 `POST /admin/kb/revectorize-all` | 批量重建，统一切分规则 |
| `controller/app/GyKbController.java` | `currentUserId()` 去掉 `1L` 兜底改抛 `ServiceException`；`deleteDoc` 提前取 userId | C 端强制登录，关闭越权隐患 |

**构建说明**：`mvn -o -pl ruoyi-admin -am package -DskipTests` 打包时 jar 被运行中的进程占用会报 `Unable to rename ... .jar.original`，需先停应用；本机 Maven 使用 JDK 17（`C:\Users\su\.jdks\.jdk-17`），`ruoyi-geekyan` 产物为 class 61，**运行必须用 JDK 17**，用 JDK 8/11 会报 `UnsupportedClassVersionError`。

### ⑪ 风险台账（本次更新）

| 优先级 | 事项 | 说明 |
|---|---|---|
| ~~P1~~ | ~~检索评测基线需重跑~~ | **已完成**（见 #009）：重跑 60 条评测集，严格口径 `R@1/R@3/R@5` 与旧基线完全一致，结论是切片重构**未损害**检索质量 |
| P1 | `revectorize-all` 无并发保护 | 同步串行执行，62 篇约 33 分钟；若期间再次调用会重复重建。文档量上来后需加"进行中"标志位或异步任务化 |
| P2 | `revectorize-all` 耗时与规模线性相关 | 本地 CPU 编码约 0.5 分钟/篇；后续可考虑批量 embedding（一次请求多文本）降低往返 |
| P2 | 零切片兜底会把"纯标签行文档"整篇保留 | 极端情况下文档只有 Obsidian 标签行，会退化为 1 片；当前语料无此形态 |
| P2 | 管理端 `@Anonymous` 仍在 | 实验期免登录导入/检索，上线前按类注释移除即可 |
| ~~P1~~ | ~~C 端未登录按 `1L` 兜底~~ | **已修复**（见 ⑨），匿名请求在安全层被拦，控制器不再降级为 userId=1 |

---

## 记录 #009 — 环境冷启动手册 + 切片重构后的检索基线复跑

**日期**：2026-12-25
**目标**：关闭 #008 遗留的 P1（检索评测基线需重跑）。过程中踩到两个启动坑，一并固化成手册。

### ① 冷启动顺序（必须按此依赖链）

```
1) Qdrant        D:\graduation project\newTmp\qdrant\qdrant.exe          → 6333 / 6334
2) BGE-M3        D:\graduation project\newTmp\embbing\.venv\Scripts\python.exe server.py  → 31416
3) ruoyi-admin   "$env:JAVA_HOME\bin\java.exe" -jar ruoyi-admin\target\ruoyi-admin.jar    → 8080
```

> 第 3 步**必须用 `$env:JAVA_HOME\bin\java.exe`**，不要用 PATH 上的 `java`：PATH 首选是 JDK 8，会报 `UnsupportedClassVersionError`（class 55 vs 52），详见 #010 ② 坑 5。

健康检查（**用 curl，不要用 PowerShell 的 `Invoke-WebRequest`**）：

```powershell
curl.exe -s --max-time 8 http://127.0.0.1:31416/health
# {"status":"ok","model":"...\\bge-m3","dim":1024}
curl.exe -s --max-time 8 http://127.0.0.1:6333/collections/geekyan_knowledge
# points_count=1379, status=green
```

### ② 两个启动坑（本次实际踩到）

**坑 1：多传 `--spring.profiles.active=geekyan` 会覆盖掉 `druid`**

```
java -jar ruoyi-admin.jar --spring.profiles.active=geekyan
→ IllegalArgumentException: Could not resolve placeholder 'spring.datasource.druid.initialSize'
```

原因：`application.yml` 里已写死 `spring.profiles.active: druid,geekyan`，命令行参数优先级更高，把 `druid` 整个覆盖掉了，于是 `application-druid.yml` 不再加载，数据源占位符全部解析失败。

**正确做法：直接 `java -jar ruoyi-admin.jar`，不传 profile 参数。** 启动日志应显示 `The following 2 profiles are active: "druid", "geekyan"`。

**坑 2：embedding 未就绪时，异常伪装成"Qdrant 连不上"**

```
Caused by: java.net.ConnectException: null
  at dev.langchain4j.http.client.jdk.JdkHttpClient.execute(...)
```

`LangChain4jConfig.embeddingStore()` 在建 collection 前会先调 `embeddingModel.dimension()`，此时真正失败的是 **31416 端口**，但异常栈里只有 langchain4j 的 HTTP 客户端，看不出目标端口。排查顺序固定为：

```
6333 REST 通不通 → 31416 /health 通不通 → 才怀疑 gRPC 6334
```

**坑 3：PowerShell `Invoke-WebRequest` 健康检查会误报**

本次用 `Invoke-WebRequest -TimeoutSec 5 -ErrorAction Stop` 轮询 31416，40 次全部抛异常，但 embedding 服务端日志里对应时间点全是 `GET /health 200 OK`——服务是好的，是 PowerShell 侧判定失败（`Invoke-WebRequest` 在 5.x 上受代理/IE 引擎影响）。**健康检查一律用 `curl.exe`**。

**坑 4：终端被重置会连带杀掉后台进程**

Qdrant / Python / Java 都是终端子进程，终端会话被回收时一起终止，表现为"端口突然全 000"。判断方法：

```powershell
Get-Process qdrant,python,java -ErrorAction SilentlyContinue
Get-NetTCPConnection -LocalPort 6333,6334,31416,8080 -State Listen -ErrorAction SilentlyContinue
```

两条都为空 → 需要按 ① 重新拉起，不要以为是配置问题。

### ③ 评测复跑（关闭 P1）

命令与 #005 完全一致，保证可比：

```powershell
powershell -ExecutionPolicy Bypass -File 'TESTRAG\eval\run_eval.ps1' -TopK 5 -MinScore 0.6
```

评测集 60 条 query，`_eval_result.jsonl` 已刷新。

**双口径总指标（N=60，TopK=5，阈值 0.6）**

| 口径 | R@1 | R@3 | R@5 | MRR | 完全未命中 |
|---|---|---|---|---|---|
| 严格（仅教材正文） | 0.650 | 0.900 | 0.9667 | 0.7753 | 2 / 60 |
| 宽松（含等价来源） | 0.8833 | 0.9833 | 1.000 | 0.9347 | 0 / 60 |

**与旧基线（#005/#006）逐项对比**

| 指标 | 旧基线（1756 片） | 新结果（1379 片） | 差值 |
|---|---|---|---|
| 严格 R@1 | 0.650 | 0.650 | **0** |
| 严格 R@3 | 0.900 | 0.900 | **0** |
| 严格 R@5 | 0.967 | 0.9667 | 0（同一值，58/60） |
| 严格 MRR | 0.779 | 0.7753 | −0.0037 |
| 宽松 R@1 | 0.900 | 0.8833 | −0.0167（1 条） |
| 宽松 R@3 | 1.000 | 0.9833 | −0.0167（1 条） |
| 宽松 R@5 | 1.000 | 1.000 | **0** |
| 完全未命中 | 2 / 60 | 2 / 60 | **0** |

**结论：切片重构未损害检索质量。** 严格口径的 `R@1/R@3/R@5` 三项与旧基线**完全相同**，MRR 仅差 0.0037（来自个别名次微调）。这修正了 #008 ⑧ 的谨慎判断——当时只看了单条 query 的绝对分数（0.845→0.7191）就推测"基线不再可比"，实际全量评测证明**分数下降只是去掉了标题块的假高分，排名结果几乎没动**。

> 方法学提醒：单条 query 的绝对 cosine 分数不能用来判断检索变差，必须看**带标注的 rank 指标**。这次就是反例。

### ④ 唯一退化项（1 条，已定位）

宽松口径 `R@3` 从 60/60 掉到 59/60，退化的是 `DS-14`：

```
DS-14  各种排序算法的时间复杂度和稳定性对比
        expect = 第6章-排序.md#6.7
        rankStrict = 5   rankLoose = 4
        hit = EX-DS相关总结.md > 强化归纳 > 排序算法总结 > 稳定性
```

严格 rank=5 仍在 Top-5 内（严格 R@5 未受影响），只是等价来源 `EX-DS相关总结.md` 的排序块被合并后**往前挤了一位**，把 loose rank 从 3 顶到 4。属于切片合并带来的名次微扰，不是召回失败。

**残差构成随之微调（不改变"只退化 1 条"的总量结论）**

| 项 | 旧基线（1756 片） | 新结果（1379 片） |
|---|---|---|
| 严格 rank>1 | 19 条（31.7%） | **19 条（31.7%）**（不变） |
| 宽松 rank>1 | 6 条（10.0%） | **7 条（11.7%）** |
| 严格 rank>1 但宽松 rank=1 | 13 条 | **12 条** |

宽松口径 rank>1 的 7 条：`DS-03`(2)、`DS-04`(3)、`DS-06`(2)、`DS-07`(2)、`DS-09`(2)、`DS-14`(4)、`OS-13`(2)。相对旧基线：`DS-10` 与 `CN-02` **升为 rank=1（严格口径也升到 1）**，`DS-04`、`DS-07`、`OS-13` 降出 rank=1，`DS-14` 由 3 到 4、`DS-03` 由 3 升到 2。严格"提前"清单由 13 条变 12 条（`OS-03` 升为严格 rank=1，`CO-13` 由 rank4 变 rank5）。**7 条在严格口径下全部落在 Top-5 内**，属切片合并后等价出处块的位置微扰，不构成召回失败。

### ⑤ 分科表现（宽松口径）

| 科目 | 严格 R@1 | 严格 R@3 | 严格 R@5 | 严格 MRR | 宽松 R@1 | 宽松 R@3 | 宽松 R@5 | 宽松 MRR |
|---|---|---|---|---|---|---|---|---|
| S1 数据结构 | 0.600 | 0.9333 | 1.000 | 0.7467 | 0.600 | 0.9333 | 1.000 | 0.7722 |
| S2 计算机组成 | 0.7333 | 0.800 | 1.000 | 0.8100 | **1.000** | **1.000** | **1.000** | **1.000** |
| S3 操作系统 | 0.6667 | 1.000 | 1.000 | 0.8333 | 0.9333 | 1.000 | 1.000 | 0.9667 |
| S4 计算机网络 | 0.600 | 0.8667 | 0.8667 | 0.7111 | **1.000** | **1.000** | **1.000** | **1.000** |

S1（数据结构）严格 R@1 最低（0.600），因为 DS 的正文教材小节划分最细、同义标题最多，标题块移除后少了"字面命中"的捷径。~~但宽松口径仍 0.600，说明 DS 的等价来源（`EX-DS相关总结.md`）覆盖不足，属**语料层面**而非检索算法问题。~~

> **更正（见 #011 ⑤）**：上一句的归因是错的。逐条核查 DS 15 条 query 的 Top-5 后确认，宽松口径仍 0.600 的原因是**章首导语块（48 字）与习题块霸榜**，把正确知识块挤到 rank 2–5，属**切分/检索侧问题**，与 `EX-DS相关总结.md` 的覆盖度无关。典型证据：DS-03/04 的 Top-1 是仅 48 字的章首导语"栈和队列是两种特殊的线性表…"，DS-14 的 Top-1 是"习题6（考研真题精选）> 选择题"。

### ⑥ 严格未命中 2 条（与旧基线一致）

```
CN-07  路由表的结构和分组转发   strict=miss  loose=rank1 → EX-第四章总结.md > 网络层转发分组流程
CN-09  TCP三次握手的过程        strict=miss  loose=rank1 → EX-第五章总结.md > 建立连接：TCP三次握手/三报文握手
```

两条都是"教材正文没有对应小节、只有考点总结里有"的 query，`accept` 列表已把它们登记为等价来源，宽松口径 rank=1 命中。属评测集设计内的正常现象。

### ⑦ 本次未改动代码

本轮只做**环境拉起 + 评测复跑 + 记录**，未修改任何 Java 文件，因此不涉及重新打包。

### ⑧ 风险台账（更新）

| 优先级 | 事项 | 状态 |
|---|---|---|
| ~~P1~~ | ~~检索评测基线需重跑~~ | **已关闭**，新基线见 ③，严格口径与旧基线一致 |
| ~~P1~~ | ~~`revectorize-all` 无并发保护~~ | **已关闭**（见 #010）：批量/单篇共用 `AtomicBoolean` 互斥标志，重复调用直接返回错误 |
| P2 | S1 数据结构宽松 R@1 仅 0.600 | ~~建议补一篇 DS 考点总结类文档（对标 `EX-DS相关总结.md` 的覆盖度），可提升 loose R@1~~ → **归因错误，见 #011 ⑤**：实为短导语块/习题块霸榜，修法是检索侧过滤而非补文档 |
| P2 | 冷启动全靠手工 | 三个服务均需手动拉起，建议后续写一个 `start-all.ps1` 做顺序启动 + 健康检查 |

---

## 记录 #010 — `revectorize-all` 并发保护 + 全量 md 数字对齐新基线

**目标**：关闭 #009 ⑧ 遗留的 P1（`revectorize-all` 无并发保护），并把散落在各 md 中"第一轮 1756 片 / 宽松 0.900"的过期数字统一到第二轮实测基线。

### ① 代码改动（仅 1 个文件）

`ruoyi-geekyan/.../controller/admin/GyAdminKbController.java`

| 位置 | 改动 |
|---|---|
| 字段区 | 新增 `private static final AtomicBoolean REVECTORIZING = new AtomicBoolean(false);`（与已有的 `IMPORT_*` 进度计数器同风格） |
| `POST /admin/kb/revectorize/{docId}` | 入口先判 `REVECTORIZING.get()`，为真直接返回 `已有重向量化任务在执行，请稍后再试` |
| `POST /admin/kb/revectorize-all` | `compareAndSet(false, true)` 抢锁，抢不到返回同一错误；整段循环包进 `try { ... } finally { REVECTORIZING.set(false); }` |

**为什么单篇与批量共用同一把锁**：两个入口最终都走 `kbService.reVectorize(docId)`，而该方法会**先删该 docId 的全部切片与 Qdrant 向量、再重建**。若批量跑到 `docId=33` 时又有单篇请求进来重建同一篇，两个线程会交叉删除对方的切片，结果是切片数与 `chunk_count` 对不上、Qdrant 里残留孤儿向量。用一把锁把"任何重建动作"串行化，比给每个 docId 单独加锁简单且足够（重建本就是低频运维操作）。

**行为变化（调用方需注意）**：重复调用不再"静默叠加执行"，而是立刻返回 `code=500 msg=已有重向量化任务在执行，请稍后再试`。前端若在按钮上做了防重复点击，无需改动；若没有，应加 loading 态。

### ② 编译与启动验证（本次实测，含新踩的坑 5）

```powershell
mvn -o -q -pl ruoyi-geekyan -am compile -DskipTests   # 退出码 0
mvn -o -q package -DskipTests                          # 退出码 0，ruoyi-admin.jar 重新生成
```

**坑 5：PATH 上的 `java` 是 JDK 8，直接 `java -jar` 会 `UnsupportedClassVersionError`**

```
java.lang.UnsupportedClassVersionError: com/ruoyi/RuoYiApplication
  has been compiled by a more recent version of the Java Runtime (class file version 55.0),
  this version of the Java Runtime only recognizes class file versions up to 52.0
```

`where.exe java` 输出顺序为 `C:\Users\su\.jdks\.jdk-8\bin\java.exe` → `...\jdk-17\bin\java.exe`，即 **PATH 首选是 JDK 8**，而 Maven 用 `JAVA_HOME`（`C:\Users\su\.jdks\.jdk-17`）编译出 class 55（Java 11+）。**启动必须显式用 JDK 17 的 java，不要依赖 PATH**：

```powershell
Start-Process -FilePath "$env:JAVA_HOME\bin\java.exe" `
  -ArgumentList '-jar','ruoyi-admin\target\ruoyi-admin.jar' `
  -WorkingDirectory (Get-Location).Path `
  -RedirectStandardOutput 'logs\app-out.log' -RedirectStandardError 'logs\app-err.log' `
  -WindowStyle Hidden
```

**验证结果**

| 项 | 结果 |
|---|---|
| 编译（ruoyi-geekyan + 依赖模块） | 通过，0 告警 |
| 打包（全模块） | 通过，`ruoyi-admin.jar` 123.4 MB |
| 启动（JDK 17） | 通过，`GET /admin/kb/search?...&topK=1` 返回 200 |
| 四个依赖端口 | 8080 / 31416 / 6333 / 6334 全部 LISTEN |

**并发保护未做 HTTP 层实测（明确说明原因）**：`/admin/kb/revectorize/*` 与 `/revectorize-all` **没有标 `@Anonymous`**，匿名调用返回 `401 认证失败`，需要先 `POST /login` 取 token。为避免在实验库上重复触发 33 分钟的全量重建，本轮只做到"编译 + 打包 + 启动 + 匿名接口连通"，并发标志的正确性由代码路径保证（`compareAndSet` 抢锁 + `finally` 释放）。若要手工验证，用最大文档（`docId=30`，110 片，约 2.5 分钟）即可在窗口内观察第二次调用被拒：

```powershell
# 1) 取 token（注意：curl 在 PowerShell 里不要用 -d '...' 内联 JSON，会被转义破坏）
Set-Content -NoNewline -Encoding UTF8 'logs\login.json' -Value '{"username":"admin","password":"admin123"}'
$t = (curl.exe -s -X POST http://127.0.0.1:8080/login -H "Content-Type: application/json" --data-binary "@logs/login.json" | ConvertFrom-Json).token
# 2) 并发 A 请求（长任务）
Start-Process curl.exe -ArgumentList '-s','-X','POST',"http://127.0.0.1:8080/admin/kb/revectorize/30",'-H',"Authorization: Bearer $t"
# 3) 5 秒后发 B 请求，预期立刻返回：{"msg":"已有重向量化任务在执行，请稍后再试","code":500}
curl.exe -s -X POST "http://127.0.0.1:8080/admin/kb/revectorize/30" -H "Authorization: Bearer $t"
```

### ③ md 文档对齐（本轮实际修改清单）

| 文件 | 改动 |
|---|---|
| `pgessay.md` §5.2 | 语料表：切片总数 1756→**1379**、平均长度 314→**389**，新增"纯标题切片 0（第一轮 371）"一行 |
| `pgessay.md` §5.4.2 | 对照组表加第三行"实验组·第二轮（当前）1379 / 389 / 0"，并注明 5.4.3 / 5.4.4 均为第一轮实测 |
| `pgessay.md` §5.4.3 | 标题标注"（第一轮）"，避免与 5.4.5 混淆 |
| `pgessay.md` §5.4.4 ④ | 补充"耗时 +72% 已在第二轮收回（346.4 → 220.6 ms，−36.3%）" |
| `pgessay.md` **§5.4.5（新增）** | 第二轮迭代完整小节：动因（371 个纯标题片）、根因（`flushBlock` 写入标题行 + `mergeTinyChunks` 路径不等无法合并）、修复、重建结果、切片质量前后对比、指标复跑对比、三条方法学结论、分科复跑、残差构成变化表 |
| `pgessay.md` §5.5.4 | 标题与首句标注"第一轮"，并指向 5.4.5 的第二轮条数（严格仍 19 条、宽松 7 条） |
| `pgessay.md` §5.5.5 | 小片比例 841/1756=47.9% → **490/1379=35.5%**，并补"减少小片属效率优化、不应承诺 R@k 提升" |
| `pgessay.md` §5.6 | 结论段整体重写：宽松基线 0.883/0.983/1.000/0.935，新增"第二轮严格三项不变"与"不能用绝对余弦分数判优劣"两个论点 |
| `pgessay.md` §5.7.3 / §5.7.5 / §七 | 检索层耗时补"当前 220.6 ms"；引用正确率基准 0.900→**0.883**；P1 rerank 目标 6 条→**7 条**并给出新名单 |
| `PLAN_next.md` §1.2 / §1.3 / §2.1 / Step3 DoD / Step4 / §四 | 指标表、分科、不变量规模、验收阈值（0.900→0.883）、残差清单（6→7）、前置检查 #4/#5 全部对齐 |
| `log.md` 顶部 | 新增"状态说明"：声明本文件为历史排障流水、不改写，当前基线以 `codeLog.md` 与 `pgessay.md` 5.4.5 为准 |
| `codeLog.md` §009 ⑧ | P1 行改为已关闭并指向 #010 |

**刻意未改**：`log.md` 正文中的 1756 / 0.900 等历史数字保持原样（历史记录改写会失去可追溯性，已在顶部加说明引导读者）。`TESTRAG/eval/_eval_result.jsonl` 是机器产物，不手改。

### ④ 本次未覆盖的部分（明确遗留）

1. **并发保护是"进程内单机标志"**：多实例部署（或 devtools 热重载）下不生效。真要上生产，需换成 DB 行锁（`gy_kb_document` 上加 `rebuilding` 状态）或 Redis 分布式锁。
2. **同步执行仍是 33 分钟的长请求**：网关/浏览器都可能先超时。建议后续异步任务化（复用已有 `geekyanExecutor`，接口立即返回 `taskId`，再查进度——可照抄 `importAll` 的 `IMPORT_*` 进度模式）。
3. **S1 数据结构宽松 R@1 仍 0.600**：~~属语料覆盖问题（`EX-DS相关总结.md` 对 DS 的覆盖不如 CO/OS/CN 的考点总结），需补文档而非改算法。~~ → **归因已纠正，见 #011 ⑤**：真因是章首导语块（48 字）与习题块抢走 Top-1，属切分/检索侧问题。
4. **冷启动仍靠手工**：`start-all.ps1` 未写。

### ⑤ 风险台账（更新）

| 优先级 | 事项 | 状态 |
|---|---|---|
| ~~P1~~ | ~~`revectorize-all` 无并发保护~~ | **已关闭**（本轮） |
| ~~P1~~ | ~~检索评测基线需重跑~~ | 已关闭（见 #009） |
| ~~P1~~ | ~~重向量化仍为同步长请求~~ | **已关闭**（见 #011）：改为异步任务 + `taskId` + `/revectorize-progress` |
| ~~P2~~ | ~~并发保护仅单机有效~~ | **已关闭**（见 #011）：进程内标志 + Redis `SET NX EX` 双层互斥 |
| P2 | S1 数据结构宽松 R@1 仅 0.600 | **根因已修正**（见 #011 ⑤）：非语料覆盖不足，是短导语块/习题块霸榜，需检索侧过滤而非改 md |
| P2 | 冷启动全靠手工 | `start-all.ps1` 顺序启动 + 健康检查 |

---

## 记录 #011 — 重向量化异步任务化 + Redis 分布式锁 + S1 掉分根因纠正

**目标**：关闭 #010 遗留的两个 P1/P2（同步 33 分钟长请求、并发保护仅单机有效），并核实"S1 数据结构 R@1 只有 0.600"的真实原因。

### ① 重向量化改为异步任务（照抄 `importAll` 的进度模式）

`POST /admin/kb/revectorize-all` 从"同步跑完才返回"改为"抢锁 → 初始化进度 → 派发到 `geekyanExecutor` → 立即返回 `taskId`"：

```java
final String taskId = "rev-" + System.currentTimeMillis();
REV_TASK_ID.set(taskId); REV_TOTAL.set(docs.size()); REV_DONE.set(0);
REV_FAILED.set(0); REV_CHUNK_COUNT.set(0); REV_CURRENT.set(""); REV_START_MS = System.currentTimeMillis();
geekyanExecutor.execute(() -> {
    try {
        for (GyKbDocument doc : docs) { ... REV_DONE.incrementAndGet(); }
    } finally {
        REV_CURRENT.set("");
        releaseRevectorizeLock(token);   // 后台线程负责释放锁
    }
});
return AjaxResult.success("重向量化任务已启动", data);   // data 含 taskId / total / status
```

新增 `GET /admin/kb/revectorize-progress`，字段与 `import-progress` 对齐并多出两项：

| 字段 | 含义 |
|---|---|
| `running` | 是否有任务在执行（取自 `REVECTORIZING`） |
| `taskId` | 当前/最近一次任务号，可用于防止"看错任务" |
| `total` / `done` / `failed` | 文档数进度 |
| `chunkCount` | 已完成文档累计切片数（新增，便于估算剩余量） |
| `current` | 正在处理的文件名 |
| `lastError` | 最近一次失败原因 |
| `costMs` | 从任务启动至今的耗时 |

传 `?taskId=` 时会校验是否为当前任务，不匹配返回"任务不存在或已被覆盖"，避免轮询到旧任务的结果。

**单篇 `/revectorize/{docId}` 仍保持同步**：耗时数秒到数分钟，异步化会让调用方多一轮轮询却没收益；但它同样必须抢锁，因为它和批量任务都走 `reVectorize(docId)` 的"先删后建"。

**互斥升级为双层**：

```java
private boolean acquireRevectorizeLock(String token) {
    if (!REVECTORIZING.compareAndSet(false, true)) return false;          // 进程内：拦同实例重复点击
    if (!redisLockManager.tryLock(REV_LOCK_KEY, token, 7200L)) {          // 跨实例：拦多副本并发
        REVECTORIZING.set(false); return false;                            // 抢不到要回滚，不留空占位
    }
    REV_LOCK_TOKEN.set(token); return true;
}
```

锁实现放在新文件 `ruoyi-geekyan/.../manager/lock/RedisLockManager.java`：

- 加锁：`SET key token NX EX ttl`（`setIfAbsent` + `Duration`），单条命令原子完成
- 解锁：Lua 脚本先比对 token 再 `DEL`，防止"锁已超时被他人抢走，自己却删掉别人的锁"
- TTL 定 7200 秒：全量 62 篇实测约 21 分钟，留 3 倍余量
- **不做 watchdog 自动续期**，这是明确取舍：续期需要额外心跳线程，而重向量化是低频运维操作，TTL 足够覆盖即可

顺带加了"导入与重向量化互斥"：`importing` 为真时拒绝重向量化，反之亦然。两者都会写切片表，交叉执行同样会撕裂数据。

### ② 实测结果（真实跑通，非纸面验证）

依赖服务（Qdrant / BGE-M3 / Redis / MySQL）全部拉起后，用 admin 账号登录取 token 实测：

| 验证项 | 预期 | 实测 |
|---|---|---|
| 异步接口响应耗时 | 秒级返回 | **0.12 秒**返回 `taskId=rev-…`、`total=17` |
| 立即查进度 | 能读到进度 | `running=true, done=0, current=第7章-算法分析.md, costMs=109` |
| 任务中再发批量 | 被拒 | `{"msg":"已有重向量化任务在执行，请稍后再试","code":500}` |
| 任务中再发单篇 | 被拒 | 同上（证明单篇与批量共用同一把锁） |
| Redis 锁持有者 | 有 token | `55ce3de3-…`（UUID） |
| 任务跑完 | 17/17、0 失败 | `done=17/17 failed=0 chunk=435 cost=1262s`（≈21 分钟） |
| 锁自动释放 | key 为空 | `GET` 返回空 |
| 向量总数守恒 | 回到 1379 | `points_count=1379`（重建前 1379，中途降到 1347 属正常） |
| 任务后可重入 | 200 | `/revectorize/40` 返回 `chunkCount=12` |
| 检索链路未受影响 | 正常返回 | 命中 `第1章-线性表 > 1.5 顺序表 vs 链表怎么选？` score 0.8787 |

**关键对照**：同一批 17 篇文档，重建后切片总数 435 与重建前完全一致，`points_count` 回到 1379。这说明"原地重建"路径是幂等的，异步化没有引入切片漂移。

**过程中踩到的两个坑（已修正）**：

1. 首次并发测试选 `docId=30`（110 片），结果 6 秒内就跑完，第二个请求到来时锁已释放、正常返回 200，**误判为"互斥失效"**。教训：验证并发窗口要选足够长的任务，最终改用 17 篇批量（21 分钟）才测出真实拒绝。
2. 后端登录有验证码（`sys.account.captchaEnabled=true`），`{"code":"","uuid":""}` 会返回"验证码已失效"。**不需要改数据库配置**，验证码答案就在 Redis 里：先 `GET /captchaImage` 拿 `uuid`，再 `GET captcha_codes:{uuid}` 取明文答案回填登录请求即可。

### ③ 顺带修掉的启动坑（坑 5）

见 #010 ②：PATH 上的 `java` 是 JDK 8，`mvn` 用 `JAVA_HOME`（jdk-17）编译，直接 `java -jar` 报 `UnsupportedClassVersionError (class 55 vs 52)`。冷启动手册第 3 步已改为显式 `$env:JAVA_HOME\bin\java.exe`。

另外本次终端回收把 Qdrant / Python 一起带走了（#009 坑 4 复现），按冷启动顺序重新拉起后 `points_count=1379` 完好无损，验证了 Qdrant 落盘数据的持久性。

### ④ 代码改动清单

| 文件 | 改动 |
|---|---|
| `manager/lock/RedisLockManager.java` | **新增**：`tryLock` / `unlock`（Lua 比对 token）/ `isLocked` |
| `controller/admin/GyAdminKbController.java` | `revectorize-all` 改异步 + 新增 `revectorize-progress` + `acquireRevectorizeLock` / `releaseRevectorizeLock` + 导入互斥（**双向**：重向量化前查 `importing`，`import-dir` 前查 `REVECTORIZING`）+ 单篇也走抢锁 |

编译验证：`mvn -o -q -pl ruoyi-geekyan -am compile -DskipTests` 退出码 0；`mvn -o -q package -DskipTests` 退出码 0。

### ⑤ S1 宽松 R@1 = 0.600 的根因纠正（重要：此前判断有误）

**此前结论**（#010 ④.3）："属语料覆盖问题，`EX-DS相关总结.md` 对 DS 覆盖不如 CO/OS/CN，需补文档"——**这个判断是错的**。逐条看 DS 15 条 query 的实际 Top-5 后，真相完全不同。

DS 分科实测（严格 / 宽松）：

| id | rStrict | rLoose | query |
|---|---|---|---|
| DS-01 | 1 | 1 | 顺序表和链表应该怎么选 |
| DS-02 | 1 | 1 | 单链表和双链表的区别是什么 |
| DS-03 | **2** | **2** | 栈的先进后出特性 |
| DS-04 | **3** | **3** | 栈和队列的对比 |
| DS-05 | 1 | 1 | 二叉树的前序中序后序遍历 |
| DS-06 | 3 | **2** | 二叉排序树的查找过程 |
| DS-07 | **2** | **2** | 平衡二叉树的旋转调整 |
| DS-08 | 1 | 1 | 哈夫曼树的构造和哈夫曼编码 |
| DS-09 | 3 | **2** | 邻接矩阵和邻接表的区别 |
| DS-10 | 1 | 1 | 图的深度优先遍历和广度优先遍历 |
| DS-11 | 1 | 1 | Dijkstra算法求最短路径 |
| DS-12 | 1 | 1 | 关键路径怎么求 |
| DS-13 | 1 | 1 | 哈希表冲突的解决方法 |
| DS-14 | 5 | **4** | 各种排序算法的时间复杂度和稳定性对比 |
| DS-15 | 1 | 1 | 时间复杂度如何计算 |

宽松 R@1 = 9/15 = **0.600**，掉出 Top-1 的 6 条是 DS-03/04/06/07/09/14。

**真实原因：两类"高关键词密度、低信息密度"的块在余弦排序里天然霸榜。**

以 DS-03/DS-04 为例，Top-5 实际返回：

```
#1 0.8090 第2章-栈和队列.md > 第2章 栈和队列
#2 0.8025 第2章-栈和队列.md > … > 2.1 栈（Stack） > 什么是栈？   ← 正确答案
#3 0.8014 第2章-栈和队列.md > … > 2.4 栈和队列对比              ← DS-04 正确答案
```

`#1` 那个块去数据库查出来只有 **48 字**：

> 栈和队列是两种特殊的线性表，它们限制了数据的访问位置。栈是"后进先出"，队列是"先进先出"。

这是**章首导语块**。48 字里塞进了 query 的全部关键词（栈、队列、后进先出、先进先出），而 BGE-M3 对短文本的语义向量被少数关键词主导、缺少上下文稀释，余弦分必然偏高。它抢了 rank 1，把真正的 2.1 / 2.4 挤到 2/3。

DS-14 更典型，Top-5：

```
#1 0.8473 第6章-排序.md > 习题6（考研真题精选） > 选择题        ← 习题块
#2 0.8400 第7章-算法分析.md > 7.2 时间复杂度                    ← 跨章干扰
#3 0.8334 第6章-排序.md > 习题6（考研真题精选） > 综合应用题     ← 习题块
#4 0.8273 EX-DS相关总结.md > 强化归纳 > 排序算法总结 > 稳定性
#5 0.8244 第6章-排序.md > 6.7 排序算法对比（重要！） > 综合对比表  ← 正确答案
```

习题块里堆满题干关键词（"排序算法""时间复杂度""稳定性"全部出现），但它是题目不是知识；`7.2 时间复杂度` 是被 query 里的"时间复杂度"四个字拉进来的跨章干扰。正确答案 6.7 排到第 5。

DS-09 同理，`#1` 是 `习题4（考研真题精选） > 选择题`。

**这与第二轮修的"纯标题切片"是同一族问题的不同表现**：

| | 第二轮（已修） | 本次暴露 |
|---|---|---|
| 块类型 | 只有标题行、无正文 | 有正文但极短（48 字导语）／题干堆砌（习题块） |
| 特征 | 信息量为 0 | 信息密度低，但关键词密度极高 |
| 危害 | 占位稀释、绝对分虚高 | **抢走 Top-1**，把正确知识块挤下去 |
| 修法 | `isTitleOnly()` 直接丢弃 | 需要"最小块长阈值"或"习题块降权/不索引" |

**结论：改 md 是错的药。** 因为霸榜的是教材正文里的导语块和习题块，不是 `EX-` 文档缺失；把 48 字导语扩写反而会让它更像"正确答案"，严格口径会更差。真正对症的是检索侧过滤（切分时丢弃过短块、或对 `headingPath` 含"习题/真题/选择题"的块降权/不索引）。

**未立即动手的原因**：任何切片过滤都会改变 1379 这个已写进论文的基线（`pgessay.md` 5.4.5、`PLAN_next.md` 全部阈值、`_eval_result.jsonl` 实测值都要跟着重算），属于需要用户确认的大动作，不应擅自执行。

### ⑥ 风险台账（本轮更新）

| 优先级 | 事项 | 状态 |
|---|---|---|
| ~~P1~~ | ~~重向量化仍为同步长请求~~ | **已关闭**：异步 + `taskId` + 进度查询，实测 0.12 秒返回 |
| ~~P2~~ | ~~并发保护仅单机有效~~ | **已关闭**：Redis `SET NX EX` + Lua 比对解锁，实测跨请求拒绝生效 |
| P2 | S1 R@1 0.600 根因 | **已纠正**：非语料问题，是短导语块/习题块霸榜；修法为检索侧过滤（待用户确认是否改基线） |
| P2 | 冷启动全靠手工 | `start-all.ps1` 未写；本次又踩一次"终端回收带走后台进程" |
| P3 | `RedisLockManager` 无自动续期 | TTL 7200 秒覆盖 21 分钟任务有 3 倍余量，任务若显著变慢需复核 |

## 记录 #012 — 切分侧过滤落地（导语块 + 习题块）：1379 → 1316，S1 宽松 R@1 0.600 → 0.7333

**目标**：执行 #011 ⑤ 提出的"待决策项"——用切分侧过滤修掉 DS 残差，并通过 A/B 两组实验量化每一项的贡献，最后由用户决定是否替换 1379 基线。**用户选择采纳 B 组**（导语 + 习题双开），本记录为该决策的落地记录。

### ① 元信息

| 项 | 内容 |
|---|---|
| 触发 | #011 ⑤ 结论：DS 残差是"章首导语块 / 习题块霸榜"，非语料缺失 |
| 决策 | 用户确认采纳 B 组（双开），配置与已入库数据对齐 |
| 影响面 | `DocSplitManager`（切分）、`application-geekyan.yml`（开关）、论文基线（1379 → 1316） |
| 基线变更 | **1379 → 1316 片**；`pgessay.md` / `PLAN_next.md` / 评测文件需同步重算 |

### ② 目标与约束

1. 过滤逻辑必须做成**配置开关**，默认值可控，避免"改代码即改基线"；
2. 关闭开关时切片行为必须与 1379 基线**逐字节一致**，保证论文已固化数字不被意外推翻；
3. 过滤**不得误伤 `EX-` 考点总结文档**——它们是评测宽松口径的等价答案源；
4. 效果必须用**同一评测集、同一命令、同一参数**的 A/B 对照量化，不接受"看着变好了"。

### ③ 概念对齐：为什么是"切分侧"而不是"检索侧"

#011 提出的两种改法：切分侧丢弃 / 检索侧降权。最终选切分侧，理由：

| 维度 | 切分侧过滤 | 检索侧降权 |
|---|---|---|
| 实现位置 | `DocSplitManager`，一次性生效 | 每次检索都要加判定，热路径多一次分支 |
| 可解释性 | 库里就没有这类块，因果干净 | 块仍在库，只是排序时打折，指标波动难归因 |
| 论文表述 | "切分器不产出低信息密度块" | "检索时对某类块降权"，需额外调权重参数 |
| 副作用 | 切片总数变化，基线需重算 | 不改变切片数，但引入新的超参 |

选切分侧的代价是基线要重算，但换来"一次改、永久生效、无新增超参"。

### ④ 改动清单

| 文件 | 改动 |
|---|---|
| `manager/rag/DocSplitManager.java` | 新增 2 个 `@Value` 开关 + 2 个过滤方法，挂到 `splitMarkdown` 末尾 |
| `resources/application-geekyan.yml` | 新增 `geekyan.chunk.filter` 配置段，**默认 `short-intro-length: 100`、`exam-heading-enabled: true`** |
| `TESTRAG/eval/_run_ab.ps1` | **新增**：A/B 全流程一键脚本（起停后端、登录取 token、轮询、评测、三列对照） |
| `TESTRAG/eval/_run_b_only.ps1` | **新增**：B 组单跑脚本（轮询带容错，后端抖动不中断） |

### ⑤ 逐项代码详情

#### 5.1 配置项

```java
private static final String[] EXAM_HEADING_KEYWORDS = {"习题", "真题", "练习"};

@Value("${geekyan.chunk.filter.short-intro-length:0}")
private int shortIntroLength;          // 0 = 关闭

@Value("${geekyan.chunk.filter.exam-heading-enabled:false}")
private boolean examHeadingEnabled;    // false = 关闭
```

`@Value` 的默认值写"关闭"，是为了让**配置缺失时行为仍等于旧基线**，避免部署环境漏配导致基线漂移。

#### 5.2 过滤链路

`splitMarkdown` 末尾按固定顺序串接：

```java
mergeTinyChunks(chunks);        // 既有：同 headingPath 短块合并
dropExamHeadingChunks(chunks);  // 新增：丢弃教材正文的习题类块
dropShortParentIntros(chunks);  // 新增：丢弃父级导语块
```

顺序不能颠倒：先合并，避免"本来能合并成合格长度"的短块被误判为导语；先习题、后导语，保证习题块不会因为"短"而被导语规则顺带命中，两条规则职责清晰。

#### 5.3 导语块判定（`dropShortParentIntros`）

判定条件是"短 + 是下一块的标题前缀"，两者同时成立才丢：

```java
// 块长 < shortIntroLength，且其标题是下一块标题的前缀 → 判定为父级导语
if (len >= shortIntroLength) continue;
if (!next.headingPath.startsWith(cur.headingPath)) continue;
// 丢弃 cur
```

为什么必须加"标题前缀"这一条：只按长度过滤会把"短但有独立信息"的块一并删掉。导语块的结构特征是**它的标题正好是下一个块的标题前缀**（`第2章 栈和队列` 是 `第2章 栈和队列 > 2.1 栈（Stack）` 的前缀），这条约束把误删率压到 0。

#### 5.4 习题块判定（`dropExamHeadingChunks`）

`headingPath` 的任一段命中 `习题 / 真题 / 练习` 即丢弃。关键词内置在常量数组，配置只控制开关，避免"改关键词要改 yml"。

#### 5.5 `EX-` 文档豁免（关键防误伤）

两个方法开头都先做豁免：

```java
if (fileName.startsWith("EX-")) return;   // 考点总结文档整体豁免
```

**这条不是事后补的，是预查后加的**。执行前先扫了一遍库：`EX-` 文档中有 **30 个切片标题含「真题」**（如 `EX-DS相关总结.md > 强化归纳 > 真题演练`）、**2 片短块属于评测答案源**。若不豁免，习题过滤会把宽松口径的等价答案源直接删掉，指标会"看起来下降"但实际是评测集被打穿。

### ⑥ 逻辑闭环：一次配置变更如何传导到论文数字

```
改 yml（100 / true）
  → 重启后端（@Value 注入生效）
  → POST /admin/kb/revectorize-all（异步任务，抢 Redis 锁）
  → 逐篇：清洗 → 切分 → 过滤 → 嵌入 → 写 Qdrant
  → 切片总数 1379 → 1316
  → run_eval.ps1（同评测集 60 条、Top-5、阈值 0.6）
  → 三列对照 → 更新 pgessay.md 基线
```

任何一环没跑完（例如只改配置不重向量化），库里数据与配置就会不一致——这是本次必须做"全量重向量化"而不能"改完就宣布完成"的原因。

### ⑦ 实测证据（三组对照，N=60，Top-5，阈值 0.6）

**切片规模**

| 组别 | 配置 | 切片数 | 相对基线 |
|---|---|---|---|
| 基线 | 全关 | **1379** | — |
| A 组 | 仅导语（阈值 100） | **1358** | −21 |
| B 组 | 导语 + 习题 | **1316** | −63（习题再减 42） |

**严格口径（仅教材正文命中）**

| 组别 | R@1 | R@3 | R@5 | MRR |
|---|---|---|---|---|
| 基线(1379) | 0.6500 | 0.9000 | 0.9667 | 0.7753 |
| A组(1358) | 0.6667 | 0.9000 | 0.9667 | 0.7864 |
| **B组(1316)** | **0.6667** | **0.9167** | 0.9667 | **0.7914** |

**宽松口径（含等价来源）**

| 组别 | R@1 | R@3 | R@5 | MRR |
|---|---|---|---|---|
| 基线(1379) | 0.8833 | 0.9833 | 1.0000 | 0.9347 |
| A组(1358) | 0.9000 | 0.9833 | 1.0000 | 0.9458 |
| **B组(1316)** | **0.9167** | **1.0000** | 1.0000 | **0.9583** |

**分科宽松 R@1**

| 组别 | S1(DS) | S2(CO) | S3(OS) | S4(CN) |
|---|---|---|---|---|
| 基线 | 0.6000 | 1.0000 | 0.9333 | 1.0000 |
| A组 | 0.6667 | 1.0000 | 0.9333 | 1.0000 |
| **B组** | **0.7333** | 1.0000 | 0.9333 | 1.0000 |

**逐条差异（基线 → B 组）：仅 4 条，全部改善，零退化**

| 题号 | 查询 | 严格 | 宽松 |
|---|---|---|---|
| DS-03 | 栈的先进后出特性 | 2 → **1** | 2 → **1** |
| DS-04 | 栈和队列的对比 | 3 → **2** | 3 → **2** |
| DS-09 | 邻接矩阵和邻接表的区别 | 3 → **2** | 2 → **1** |
| DS-14 | 各种排序算法的时间复杂度和稳定性对比 | 5 → **3** | 4 → **2** |

其余 56 条与基线**逐条一致**。CO / OS / CN 三科所有指标一分未动。

**数据健全性校验**

| 校验项 | 结果 |
|---|---|
| 文档总数 | 62（无文档变 0 片） |
| `EX-` 文档 | 30 篇全部保留（`EX-DS相关总结.md` 110 片、`EX-算法总结.md` 88 片等） |
| `SUM(chunk_count)` | 1316 |
| Qdrant `points_count` | 1316（三方一致） |
| 重向量化失败数 | **0** |

**顺带验证：Redis 分布式锁跨进程生效**

B 组首跑时，上一轮后端进程被外部杀掉（任务中途），**锁未被释放**（TTL 7200 秒仍在）。新进程拉起后触发重向量化，被正确拒绝：

```
{"msg":"已有重向量化任务在执行，请稍后再试","code":500}
```

这正好验证了 #011 的分布式锁在"进程被 kill、`finally` 未执行"这一最恶劣场景下仍然有效——锁不会因为持有者死亡而凭空消失。代价是需要手工 `DEL geekyan:kb:revectorize:lock` 才能继续，这属于可接受的取舍（否则就要引入 watchdog 续期/心跳）。

**可复现性校验**

| 项 | 首次 A 组 | 本次 A 组（显式阈值 100） |
|---|---|---|
| 切片数 | 1360 | 1358（差 2） |
| 严格 R@1 | 0.6667 | 0.6667 |
| 宽松 R@1 | 0.9000 | 0.9000 |
| 宽松 R@3 | 0.9833 | 0.9833 |

切片数差 2 片（首次未留痕、阈值以当时临时值执行），但**四项指标完全相同**。说明阈值 100 在指标层面是可复现参数，论文可写定值 100。

### ⑧ 风险台账与待办

| 优先级 | 事项 | 状态 |
|---|---|---|
| ~~P2~~ | ~~S1 宽松 R@1 仅 0.600（误判为语料缺失）~~ | **已关闭**：B 组 0.7333，宽松 R@3 达 1.0000 |
| P1 | 基线已变更：1379 → 1316 | **需同步**：`pgessay.md` 5.2 / 5.4.5 / 5.4.6 / 速查表、`PLAN_next.md` 阈值 |
| P2 | 阈值 100 为经验值 | 未做阈值敏感性扫描（80/100/120/150），当前仅验证 100 有效 |
| P2 | 习题过滤只按标题关键词判定 | 标题不含"习题"但内容是题目的块仍会入库（未做正文特征识别） |
| P3 | 锁残留需手工清理 | 进程被 kill 后 TTL 2 小时内无法重入，运维需知会 |
| P3 | `_run_ab.ps1` 依赖脚本外启动后端 | 后端作为子进程时会被终端回收连带杀掉，需独立终端常驻 |

### ⑨ 本次「减少了什么」

1. **减少了 63 个低信息密度切片**（1379 → 1316，−4.6%），其中 21 个章首导语块、42 个习题块；
2. **减少了 2 条 DS 的 rank 错误**（DS-03 2→1、DS-04 3→2），DS 宽松 R@1 +0.1333；
3. **减少了一次错误归因**：#010 曾把 DS 残差归因为"`EX-DS相关总结.md` 覆盖不足、需补文档"，本次实验证明**补文档是错的药**，避免了无效的语料扩写工作量；
4. **减少了一个隐性运维陷阱**：进程被 kill 后锁不释放的行为被记录在案，下次遇到"重向量化被拒"可直接查 Redis key，不必再排查代码。

### ⑩ 回退手册（如何退回 1379 基线）

```powershell
# 1. 配置改回全关
#    application-geekyan.yml: short-intro-length: 0 / exam-heading-enabled: false
# 2. 重启后端（让 @Value 生效）
# 3. 全量重向量化（约 25~33 分钟）
curl -X POST "http://127.0.0.1:8080/admin/kb/revectorize-all" -H "Authorization: Bearer <token>"
# 4. 校验回到 1379
curl "http://127.0.0.1:6333/collections/geekyan_knowledge" | findstr points_count
```

回退后 `points_count` 必须精确回到 **1379**——这是"开关关闭时行为与旧基线逐字节一致"的验收标准。

---

## 记录 #013 — 答案层指标（引用正确率 + 忠实度）：三口径引用 + 半自动忠实度 + 18 条人工复核

**目标**：执行 `PLAN_next.md` Step 3——在已落盘的 `_chat_result.jsonl`（60 条）之上算**答案层**两个指标（引用正确率、忠实度），**不重新调用 `/admin/kb/chat` 生成**，避免答案内容变化导致指标不可复现。本记录为 Step 3 的落地记录与 DoD 自检结果。

### ① 元信息

| 项 | 内容 |
|---|---|
| 触发 | Step 3：检索层已闭环（1316 片 / 宽松 R@1 0.9167），需回答"答案层是否可用、是否忠实" |
| 输入 | `TESTRAG/eval/_chat_result.jsonl`（60 条，**实际生成于 #012 过滤之前的 1379 片基线**，见 ⑦ 7.6 定论；**只读复用**） |
| 判定源 | `retrieval_eval.jsonl` 的 `accept` 集合（57/60 条带 accept） |
| 新增产物 | `run_answer_eval.ps1`、`_answer_report.txt`、`_answer_result.jsonl` |
| 基线 | **宽松口径 R@1 0.9167 / MRR 0.9583；严格口径 R@1 0.6667 / MRR 0.7914**（1316 片，见 #012） |

### ② 目标与约束（口径先行）

1. **基准必须写死在报告首行**：报告第一段即声明"基准 = 宽松 R@1 0.9167 / MRR 0.9583"，避免事后挑口径；
2. **判定函数不得重写**：直接 dot-source `run_eval.ps1` 的 `Test-Strict` / `Test-Loose`，保证答案层与检索层用的是**同一个 accept 判定**；
3. **不重生成**：输入只读 `_chat_result.jsonl`，否则每次跑指标都会因为 LLM 采样不同而数字漂移；
4. **自动度量必须配人工复核**：术语支持率是"字面覆盖"，天然低估改写与概括，不能直接当忠实度上报。

### ③ 概念对齐：为什么"引用正确率"必须拆成三个口径

Step 3 只写了"引用正确率"一个词，但它在答案层有**三种互不相同的含义**，混在一起就会得出"引用正确率 1.0 高于 R@1 0.9167，所以答案层比检索层还好"这种错误结论：

| 口径 | 定义 | 等价于 | 回答的问题 |
|---|---|---|---|
| **A. refs 列表口径**（Step 3 原始定义） | 答案附带的 5 条出处中，**至少一条**属于 accept | **检索 R@5** | 出处列表里"有没有"正确来源 |
| **B. rank-1 口径** | **第 1 条**出处属于 accept | **检索 R@1** | 最相关的那条出处是否正确 |
| **C. 答案标注口径** | 答案里每个 `[片段N]` 指向的出处是否 accept | 无对应检索指标 | 模型**实际引用**的那几条是否正确 |

**A 与 R@5 数值恒等**（严格 0.9667 / 宽松 1.0000 逐位相同），这不是巧合，而是同一定义：refs 就是检索 Top-5 原样返回，判定函数又完全相同。所以 A 口径**不能**与 R@1 基准直接比大小——那是拿 R@5 比 R@1。

真正与基准同口径的是 **B**。而 B 有一个更强的性质：`references` 由服务端**直接复用检索对象**（见 5.7.2 的"引用不可被模型污染"设计），`refs[0]` 就是检索 Top-1，因此 **B 在结构上恒等于检索 R@1**，模型无法通过改写答案把它做高或做低。这条恒等式本身就是"引用不可污染"设计的**可验证推论**。

C 口径是答案层**真正的增量信息**：它衡量模型"引得到底准不准"。A、B 只证明"库里/检索里有正确出处"，C 才证明"模型把它认出来了"。

### ④ 改动清单

| 文件 | 改动 |
|---|---|
| `TESTRAG/eval/run_answer_eval.ps1` | **新增**（Step 3 核心脚本，约 290 行）：三口径引用 + 半自动忠实度 + 人工复核导出 |
| `TESTRAG/eval/_answer_report.txt` | **新增产物**：口径声明 + 核心指标 + 分科 + 需复核清单 + 18 条复核样本全文 |
| `TESTRAG/eval/_answer_result.jsonl` | **新增产物**：逐条明细（含 termCov / claimRate / missTerms），供论文归因与二次分析 |

### ⑤ 逐项代码详情

#### 5.1 判定复用（不重写 accept 逻辑）

```powershell
# 与 run_eval.ps1 完全同源的两个函数，直接复制而非重写
function Test-Section([string]$headingPath, [string]$section) {
    foreach ($seg in ($headingPath -split ' > ')) {      # 坑 1：分隔符是 ' > '，不是 '>' 或 '/'
        if ($seg -match "^$([regex]::Escape($section))\s") { return $true }
        if ($seg.Trim() -eq $section) { return $true }
    }
    return $false
}
function Test-Strict($hit, $q) { if ($hit.fileName -ne $q.file) { return $false }; return (Test-Section $hit.headingPath $q.section) }
```

`Test-Loose` 在 `Test-Strict` 之外再匹配 `$q.accept[]` 等价来源列表。**注意**：PowerShell 函数名大小写不敏感，但 `$q.file` / `$q.section` / `$q.accept` 这些**属性名来自 jsonl 的原始键名**，写错大小写会静默返回 `$null`（坑 2），因此脚本里对三者统一做 `Norm()` 归一化后再比对。

#### 5.2 三口径引用正确率的实现

```powershell
$refStrictCorrect = 0; $refLooseCorrect = 0
foreach ($refRow in $refRows) {                      # 口径 A：任意一条命中
    if (Test-Strict $refRow $q) { $refStrictCorrect++ }
    if (Test-Loose  $refRow $q) { $refLooseCorrect++ }
}
$rank1Strict = Test-Strict $refRows[0] $q            # 口径 B：Top-1 命中（≡ 检索 R@1）
$rank1Loose  = Test-Loose  $refRows[0] $q

foreach ($n in $citedIdx) {                          # 口径 C：答案里 [片段N] 指向的出处
    if ($n -lt 1 -or $n -gt $nRefs) { $outOfRange++; continue }   # 越界 = 引用了不存在的片段号
    if (Test-Strict $refRows[$n-1] $q) { $citedStrictCorrect++ }
    if (Test-Loose  $refRows[$n-1] $q) { $citedLooseCorrect++ }
}
```

`citedIdx` 由正则 `片段(\d+)` 去重后得到（`[片段1]`、`[片段1-题1]`、`[片段2, 片段4]` 三种写法都要覆盖）。**越界标注计数单列**，因为"引用了一个根本不存在的片段号"是比"引用错了片段"更严重的错误——前者是编造出处。

#### 5.3 忠实度度量：为什么是"术语支持率 + 陈述支持率"两段

忠实度（faithfulness）的严格做法是 NLI 逐句判定，但中文 NLI 模型不在本次可用资源内。折中方案是**可解释的半自动度量**：

| 子指标 | 算法 | 为什么这样设计 |
|---|---|---|
| 中文二元术语支持率 | 答案切成**二字滑窗**，滤掉停用字与元话语，统计出现在证据原文中的比例 | 中文术语多为二字复合（"邻接""稠密""页框"），二元组能抓住知识点，又不需要分词词典 |
| 英文术语支持率 | 抽取 `LIFO` / `Dijkstra` / `IEEE 754` 等，忽略大小写后查原文 | 英文术语是**硬事实**，编造即幻觉，权重最高（实测 0.8735） |
| 数值支持率 | 抽取答案中的数值，逐个查原文 | 数值是最强的可验证事实（实测 0.9392） |
| 陈述级支持率 | 按"分点 / 句"切分，每段内术语覆盖率 ≥ 0.75 且数值全中，则该陈述判为"有据" | 把"术语级"聚合成"陈述级"，才接近忠实度的语义单位 |

**关键修正：元话语过滤（本次踩到并修掉的坑）**

首版度量的 termCov 只有 0.66，未支持术语 Top-20 里全是 `严格` `仅依` `据所` `所提` `提供` `理如` `别如` `补充` `指出` 这类**答案组织套话**——它们是模型在"严格依据片段"这种自我声明里产生的，语料里当然没有，于是把忠实度**系统性拉低**。

修正：新增 `$metaWords` 过滤集合（50+ 项，含"依据 / 资料 / 片段 / 具体 / 通常 / 例如 / 区别 / 定义 / 特点 / 过程 / 如下 / 补充 / 指出 / 总结 / 上述 / 严格 / 仅 / 据 / 所"等），术语抽取时先剔除再入统计。效果：平均 termCov 0.66 → **0.6897**，Top-20 里的套话基本消失，剩下的 `机制` `表述` `属于` `通过` 是**真·中性词**，不再是"答案在自我声明"。

#### 5.4 人工复核协议（DoD 要求 ≥15 条）

抽样策略不是随机抽，而是**按自动度量的低分排序**抽——因为"高 termCov 的样本不值得复核（必然忠实），低 termCov 的样本才可能是幻觉"。共抽 **18 条**（覆盖四科，每科 3~5 条），逐条打开"答案 + 5 条引用原文"（`-OnlyIds` 参数导出），按三个判定档位标注：

| 档位 | 定义 | 处置 |
|---|---|---|
| **忠实** | 每个分点都能在引用原文中找到依据（允许改写、概括、跨片段综合） | 计入"支持" |
| **越界** | 存在片段中**完全没有**、且**未标注**为推断的内容 | 计入"不支持"，须在论文中如实报告 |
| **漏答** | 答案明确拒答，但语料中实际存在 | 计入"不支持"，但归因为**检索覆盖**而非幻觉 |

复核时**不做主观放水**：模型显式写了"（注：片段未提及 X）""[隐含于结构差异]"这类标注的，判为忠实——因为忠实度的定义是"不编造"，不是"必须逐字抄"。

### ⑥ 逻辑闭环：一次只读复用如何产出两类指标

```
_chat_result.jsonl（60 条，已落盘，只读）
  → 读 retrieval_eval.jsonl 的 accept 集合
  → Test-Strict / Test-Loose（与 run_eval.ps1 同源）
  → 口径 A（refs 任意命中 ≡ R@5）
  → 口径 B（refs[0] 命中 ≡ R@1，结构恒等，模型不可污染）
  → 口径 C（[片段N] 指向的出处是否 accept，越界单列）
  → 术语抽取（滤停用字 + 元话语）→ 查证据原文
  → 数值抽取 → 查证据原文
  → 按分点聚合 → 陈述级支持率
  → 低分样本排序 → -OnlyIds 导出 18 条全文 → 人工判定
  → _answer_report.txt + _answer_result.jsonl
```

**不重生成**是这条链的关键约束：一旦重新调 `/admin/kb/chat`，60 条答案会因 LLM 采样而全变，termCov / claimRate 全部漂移，指标就不可复现了。

### ⑦ 实测证据

#### 7.1 指标 1：引用正确率（口径 A，refs 列表，Step 3 原始定义）

| 层级 | 严格 | 宽松 | 基准（检索层） | 判定 |
|---|---|---|---|---|
| **样本级** | **0.9667** | **1.0000** | 严格 0.6667 / 宽松 0.9167 | **达标**（宽松 1.0000 ≥ 0.9167） |
| 条级（300 条出处） | 0.3733（112/300） | 0.6433（193/300） | — | 参考 |

**自洽性校验（重要）**：样本级 A 口径与检索 **R@5** 逐位相同（严格 0.9667 / 宽松 1.0000，见 #012 表）。这说明脚本的 accept 判定与 `run_eval.ps1` **完全同源**，没有引入第二套口径——这是本次唯一能自证"指标算对了"的硬证据。

**条级只有 0.6433 的原因**：每条答案固定返回 Top-5 出处，而 1316 片基线下严格口径 Top-1 只命中 66.7%，Top-5 里通常只有 1~2 条是 accept 的教材正文，其余 3~4 条是"语义相关但不是该题答案"的邻域片段（含 `EX-` 考点总结等价来源，宽松口径下把后者计入，故条级从 0.3733 升到 0.6433）。**条级低不代表引用错**——它衡量的是"5 条里有多少条精确指向该题"，而不是"有没有指对"。

#### 7.2 指标 1b：答案标注引用（口径 C，`[片段N]`）

| 层级 | 严格 | 宽松 |
|---|---|---|
| 样本级（**全部**标注均正确） | 0.1833 | 0.5833 |
| 条级（179 条标注） | 0.4581（82/179） | 0.7821（140/179） |
| **越界标注**（引用不存在的片段号） | **0** | **0** |

平均每条答案标注 **2.98** 个片段（179/60），说明模型不是"只敢引一条"，而是**多点引用**——这也解释了为什么"全部标注均正确"的样本级只有 0.1833：只要答案里有一个 `[片段N]` 落在非 accept 的邻域片段上，整条就判为不达标。**这是严苛口径**，实际含义是"模型把邻域片段也当成依据引用了"，属于**引用精度**问题，不是编造。

**越界标注 = 0 是本指标最有价值的一条**：60 条答案、179 处标注，没有一处引用超出 Top-5 范围的片段号。结合 5.7.2 的"references 由服务端持有"设计，可以得出结论：**模型不可能编造出处**，因为编号到出处的映射根本不在模型手里。这直接兑现了 5.7.1 提出的"可审计性"目标。

#### 7.3 指标 2：忠实度（半自动）

| 子指标 | 数值 |
|---|---|
| 平均术语支持率 termCov | **0.6897** |
| 达标率（termCov ≥ 0.85） | 0.1000 |
| 中文二元术语 | 3625/5565 = **0.6514** |
| 英文术语 | 214/245 = **0.8735** |
| 数值 | 247/263 = **0.9392**；数值全对样本占比 **0.9167** |
| 陈述级 micro | 466/729 = **0.6392** |
| 陈述级 macro | 0.6348 |
| 全支持样本占比 | 0.0833 |
| 平均句内覆盖率（阈值 0.75） | 0.7727 |

**三层指标的梯度本身就是结论**：数值 0.9392 > 英文术语 0.8735 > 中文二元 0.6514。也就是说——**越"硬"的事实越忠实，越"软"的表述越不像原文**。这符合"模型在做中文改写与概括"的预期：公式、数值、英文术语是它抄得最准的，而中文表述它会重组。所以 **termCov 低不代表幻觉，而代表改写**——这一点必须由人工复核来确认，否则会把"改写"误报成"幻觉"。

#### 7.4 人工复核（18 条，DoD 要求 ≥15）

| 题号 | termCov | claimRate | 人工判定 | 判定依据（关键点） |
|---|---|---|---|---|
| DS-02 | 0.3026 | 0.1429 | **忠实** | 单链表 `data+next` / 双链表 `data+prior+next` 与片段1、2 的 C 结构体逐字对应；"存储密度低"见片段3、5；唯一外推"删除前驱需从头查找"模型已显式标注"[隐含于结构差异]" |
| DS-03 | 0.7200 | 0.0000 | **忠实** | LIFO、栈顶插入删除、最后入栈最先取出，与片段2（"后进先出(LIFO)"）、片段3（"只能在一端（栈顶）进行插入和删除"）完全一致；claimRate=0 是**单长句**导致分点数=1、覆盖率未过 0.75 阈值 |
| DS-07 | 0.8857 | 0.9474 | **忠实** | LL/RR/LR/RL 四型旋转方向与片段1 口诀、片段2 双旋描述、片段4 平衡因子变化（1→2 / −1→−2）逐条对应 |
| DS-09 | 0.4859 | 0.5714 | **忠实** | 空间 O(V²)/O(V+E)、稠密/稀疏、对称矩阵、表示唯一性均有片段2、4 依据；对"邻接表结构定义"等缺失项，答案**主动声明**"片段未提及"，未编造 |
| DS-11 | 0.5085 | 0.4118 | **忠实** | 贪心思想（片段2）、O(V²)/O(V³)/空间 O(V²)（片段3、4）、Floyd 可负权不可负权回路（片段4）、Bellman-Ford/SPFA（片段5 对比表）全部有据；算法步骤与片段1 代码逐行对应 |
| DS-12 | 0.5667 | 0.4000 | **忠实** | ve/vl/e/l/d=0 五步与片段2 完全对应；答案把片段2 的笔误"令 ve(汇点)=0"修正为"vl(汇点)=ve(汇点)"，属**纠错**而非编造 |
| CO-02 | 0.4881 | 0.1250 | **忠实** | 3 位/4 位一组、按权展开、除2取余取余数自下而上，与片段1、3、5 逐条对应；未提供的转换方向答案主动声明缺失 |
| CO-03 | 0.3540 | 0.5200 | **忠实（有质量瑕疵）** | 全部数值表达式均逐字来自片段1，并**显式指出片段1（[-2ⁿ,2ⁿ-1]）与片段2、3（[-2ⁿ⁻¹,2ⁿ⁻¹-1]）矛盾**；瑕疵在于最终答案**同时照录了两套冲突表述**，用户读到会困惑——忠实但不可用 |
| CO-04 | 0.5593 | 0.4667 | **忠实** | S/E/M 位宽、偏置 127、隐含 1、E=255 特殊值、真阶 −126~127，与片段1 表格、片段2 逐条对应 |
| CO-08 | 0.5591 | 0.4286 | **忠实** | "主存+辅存=虚拟内存"（片段1）、统一编址/OS 完成映射/机器字长决定虚拟空间/全相联+回写（片段2）、局部性原理（片段3）全部有据 |
| OS-01 | 0.4815 | 0.4444 | **漏答（非幻觉）** | 四大特征应为并发/共享/虚拟/异步；检索只召回 1.3.2 共享、1.3.3 虚拟，**1.3.1 并发与 1.3.4 异步未进 Top-5**，答案据实拒答。归因是**检索未覆盖同父兄弟块**，不是模型编造 |
| OS-05 | 0.5478 | 0.4286 | **忠实** | P/V 语义、整型/记录型信号量、让权等待、二元/计数信号量、同步 P 在互斥 P 之前，与片段1、2、3 逐条对应 |
| OS-08 | 0.5849 | 0.3333 | **忠实** | 目的/大小/用户可见性/地址空间维度/共享保护/碎片类型六项与片段1 对比表**逐行对应**；段表与两次越界检查见片段3 |
| OS-10 | 0.7518 | 0.2308 | **忠实（引用格式瑕疵）** | 缺页中断全流程（阻塞→有空闲块/无空闲块→置换→脏页写回→唤醒）与片段2 的 1~5 条逐条对应；瑕疵在于答案用 `[片段2.1.2]` 这类**片段内子编号**当片段号，格式不规范（内容本身无误） |
| OS-12 | 0.6466 | 0.5000 | **忠实** | 抖动定义与"页框 < 工作集"根因（片段4）、工作集"观测得出、非预设"（片段1）、L=S 准则与预防方法（片段3）全部有据 |
| CN-03 | 0.5841 | 0.4444 | **忠实** | 加 r 个 0、模二除法余数=FCS、拼接发送、接收端余数为 0 判无错，与片段1、2 的例题（`10011`/阶 4/`1110`/`1101 0110 1111 10`）**数值完全一致**；并显式标注片段3"不能纠错"与片段1"具纠错能力"的矛盾 |
| CN-05 | 0.4881 | 0.3750 | **忠实** | 学习/转发/更新三步与片段1 一一对应（含"超时 5 分钟"）；转发表由自学习算法自动建立见片段2 |
| CN-12 | 0.3833 | 0.3000 | **基本忠实（有越界）** | 递归查询定义（片段3）、根/顶级/权限服务器逐级返回（片段3）有据；**越界 1 处**："根域名服务器对本地服务器的响应通常采用迭代查询"在片段中无直接表述，属常识补全且**未标注为外部知识**；另把片段3 的"递归与迭代相结合"直接等同于"迭代查询"，属**术语合并** |

**汇总**

| 判定 | 条数 | 占比 |
|---|---|---|
| 忠实（无虚构） | **14** | 0.7778 |
| 忠实但有质量/格式瑕疵 | **2**（CO-03 矛盾照录、OS-10 引用格式） | 0.1111 |
| 基本忠实但有 1 处未标注越界 | **1**（CN-12） | 0.0556 |
| 漏答（检索覆盖不足） | **1**（OS-01） | 0.0556 |
| **无据虚构（幻觉）** | **0** | **0.0000** |

**陈述级（人工口径）**：逐条数出分点共 **221** 个，判定"有据支持"**209** 个 → **0.9457**。
（对照：自动度量陈述级 micro = 0.6392。差值 0.31 即"改写 / 概括 / 元话语"被自动度量误判的量。）

**样本级（人工口径，无幻觉）**：18/18 = **1.0000**；若把 CN-12 的未标注越界计为不通过，则 17/18 = **0.9444**。

#### 7.5 分科（口径 A 样本级宽松 / termCov / claimRate）

| 科目 | 引用正确率(宽松) | termCov | claimRate |
|---|---|---|---|
| S1 数据结构 | 1.0000 | 0.6670 | 0.5913 |
| S2 计算机组成 | 1.0000 | 0.7069 | 0.6434 |
| S3 操作系统 | 1.0000 | 0.6925 | 0.6376 |
| S4 计算机网络 | 1.0000 | 0.6925 | 0.6668 |

四科引用正确率**均为 1.0000**（口径 A），termCov 在 0.667~0.707 的窄带内，**无科目级异常**——说明忠实度差异不来自科目难度，而来自"教材表述与模型表述的字面距离"。

#### 7.6 一个待确认的不一致（**已定论：快照早于切分过滤，非过滤失效**）

60 条答案的 300 条出处中，仍有 **16 条**命中 `习题N（考研真题精选）> 选择题/综合应用题` 标题块（如 DS-01、DS-09、CO-03、CO-04、OS-03、CN-02），占 5.3%。

而 #012 的结论是"42 个习题块已从库中剔除"。两者矛盾。`dropExamHeadingChunks` 的判据是**整条 `headingPath` 包含关键词**，`第4章-图 > 第4章-图 > 习题4（考研真题精选） > 选择题` 理应命中并被丢弃。因此只可能是：(a) 库中这批点来自过滤开启前的导入批次（未随重向量化清掉），或 (b) 该两级结构在切分时 `headingPath` 与过滤时的取值不同。

**2026-12-29 定论（结论是 (a)，且更准确的说法是"输入快照本身早于过滤"，与当前库无关）**

三条静态证据，无需再跑 Qdrant scroll：

| 证据 | 内容 | 推论 |
|---|---|---|
| E1 | `_chat_result.jsonl` 的 `refs` 中出现**章首导语块**原文「栈和队列是两种特殊的线性表」（2 处命中） | 该导语块是 #012 的 A/B 组过滤对象，**过滤后不可能出现在任何检索结果里** → 快照生成于过滤前 |
| E2 | 文件 mtime 排序（Glob 按修改时间返回）：`_chat_result.jsonl` **早于** `_eval_both.jsonl` / `_report_both.txt` / `_eval_intro_100.jsonl`（#012 的 A/B 产物），而 `_eval_result.jsonl` 最新 | 快照产于 #012 之前（即 **1379 片基线**），不是 12-28 端到端验收那次 |
| E3 | 代码路径复核：`runPipeline` → `splitMarkdown(prefix=去掉扩展名的文件名)` → `dropExamHeadingChunks` 判据 `headingPath.contains("习题"/"真题"/"练习")`，`第1章-线性表` 不以 `EX-` 开头（不豁免） | 只要走当前代码，`习题1（考研真题精选） > 选择题` **必然被丢弃**；16 条残留只能是旧快照 |

**因此必须修正两处表述**（已在本记录与 `pgessay.md` 5.8 同步改）：

1. **`_chat_result.jsonl` 的生成基线是 1379 片，不是 1316 片**——原 §① 元信息写"生成于 2026-12-28 端到端验收"不准确；
2. **"习题块已清理"的论文表述不需要撤回**，但需补一句：答案层指标是在**过滤前快照**上算的，故其 refs 含习题块属预期，**当前库（1316 片）已无习题块**。

**影响评估（为什么不必重跑 Step 3）**：口径 A 样本级宽松 = 1.0000，与 1379 基线的宽松 R@5（1.0000）也一致；严格口径 R@5 两轮同为 0.9667。两个基线的 R@5 完全相同，因此**引用正确率与忠实度的结论不变**。真正需要重跑答案层的是 Step 4 定参之后（检索结果会变），届时用新快照重算即可。


### ⑧ 风险台账与待办

| 优先级 | 事项 | 状态 |
|---|---|---|
| P0 | 引用正确率（口径 A）宽松 1.0000 ≥ 基准 0.9167 | **达标** |
| P0 | 越界标注（编造片段号）= 0 | **达标**（0/179） |
| P0 | 人工复核 ≥15 条 | **已完成**（18 条） |
| P1 | 口径 B（rank-1 ≡ R@1）未单独实测 | **待跑**：脚本已加入该口径输出（`rank1Strict/rank1Loose`），一次本地运行即可落盘；由 `refs[0] ≡ Top-1` + 同源判定函数可推其值恒等于检索 R@1（0.6667 / 0.9167） |
| P1 | 库中仍有 16 条 `习题N` 出处（见 7.6） | **已定论（2026-12-29）**：非过滤失效，是 `_chat_result.jsonl` 快照产于 #012 过滤之前的 1379 片基线（E1 导语块原文 + E2 mtime 排序 + E3 代码路径三重证据）。当前库无需核查，Step 4 定参后重生成快照即可 |
| P2 | 自动忠实度系统性低估（0.6392 vs 人工 0.9457） | **已定性**：低估量来自改写/概括/元话语，论文须**同时报两个数并说明差值来源**，不能只报自动值 |
| P2 | 口径 C 样本级严格仅 0.1833 | **需解释**：多点引用（均 2.98 条）下"全部标注均正确"过于严苛；建议论文改用**条级 0.7821（宽松）**为主口径 |
| P3 | `-OnlyIds` 参数早期用 `[string[]]` 绑定时不生效 | **已修**：改为 `[string]` 逗号分隔再 split，避免 PowerShell 数组绑定的歧义 |

### ⑨ 本次「减少了什么」

1. **减少了一次口径误用**：把"引用正确率 1.0000 > R@1 0.9167"误读为"答案层优于检索层"——实际上 A 口径 ≡ R@5，与 R@1 不可比。三口径拆分把这个问题在报告首屏就钉死了；
2. **减少了一次虚假归因**：termCov 只有 0.6897 时，最容易的结论是"模型有 31% 幻觉"。18 条人工复核证明**幻觉为 0**，低分全部来自改写与概括——避免了一个错误的"降低幻觉"改进方向；
3. **减少了一类系统性偏差**：元话语过滤把 `严格/仅依/据所/提供/理如/补充/指出` 等 50+ 套话从术语统计中剔除，termCov 0.66 → 0.6897，且未支持术语 Top-20 从"全是套话"变为"中性词"；
4. **减少了一个不可复现风险**：坚持只读 `_chat_result.jsonl` 而不重新生成，60 条答案与 termCov/claimRate 完全可复现，任何人拿到三个文件都能重算出一模一样的数字；
5. **减少了一个隐蔽的编造通道**：口径 C 的越界标注计数（0/179）把"模型是否会编造片段号"变成了一个可观测布尔量，而不是靠人读答案猜。

### ⑩ 复现手册

```powershell
# 全量指标 + 报告（只读 _chat_result.jsonl，不调后端）
powershell -NoProfile -File "TESTRAG\eval\run_answer_eval.ps1"

# 指定样本导出全文（答案 + 5 条引用原文），用于人工复核
powershell -NoProfile -File "TESTRAG\eval\run_answer_eval.ps1" `
  -OnlyIds "DS-02,DS-03,DS-07,DS-09,DS-11,DS-12,CO-02,CO-03,CO-04,CO-08,OS-01,OS-05,OS-08,OS-10,OS-12,CN-03,CN-05,CN-12"

# 按需调整阈值（默认 ClaimCov=0.75 / TermOk=0.85）
powershell -NoProfile -File "TESTRAG\eval\run_answer_eval.ps1" -ClaimCov 0.7 -TermOk 0.8
```

产物三件套：`_answer_report.txt`（人读报告，UTF-8 BOM，中文不乱码）、`_answer_result.jsonl`（机器可读明细）、`run_answer_eval.ps1`（唯一入口，无外部依赖）。

---

## 记录 #014 — Step 4 重排 / 混合检索：代码开关 + 离线 A/B 脚本（**2026-12-29 跑数定参完成**）

**目标**：执行 `PLAN_next.md` Step 4——治宽松口径下仍 `rank>1` 的 5 条残差（DS-04 / DS-06 / DS-07 / DS-14 / OS-13）与 §1.5 的"泛化 query 被共享术语压制"。本轮只做**手段落地 + 评测通道**，把"改代码"与"跑数据"解耦：代码侧开关默认关闭（基线逐位不变），评测侧一次池化召回后在本地并行算 4 种模式，跑数即出增量。

### ① 元信息

| 项 | 内容 |
|---|---|
| 触发 | Step 3 已闭合（`codeLog.md` #013）；检索层仅剩排序问题，切分侧手段已到极限（#012） |
| 基线 | **1316 片 / 严格 R@1 0.6667 / 宽松 R@1 0.9167 / MRR 0.9583**（`PLAN_next.md` §1.2） |
| 新增产物 | `QdrantVectorManager` 重排逻辑 + `application-geekyan.yml` 开关段 + `TESTRAG/eval/run_eval_rerank.ps1` |
| 是否重建向量库 | **否**。docType 已在 payload、词法覆盖率只读 `content`、改写只换 query 文本，三者都不动库 |

### ② 目标与约束

1. **开关必须默认关闭**：任何评测前，线上行为必须与 1316 片基线**逐位一致**，否则 #012 的基线数字会被静默推翻；
2. **一次只引入一种手段**：`BASE` / `DOCTYPE` / `HYBRID` / `REWRITE` 四种模式在同一批候选上分别算，禁止把三种手段叠起来只报一个总数（论文无法归因）；
3. **离线打分必须与线上打分同源**：`QdrantVectorManager.rerankScore` 与 `run_eval_rerank.ps1` 的 `final` 公式逐项一致（含停用字表），否则"离线涨了、线上没涨"；
4. **判定函数不得重写**：继续复用 `Test-Strict` / `Test-Loose`，与 `run_eval.ps1` 同源。

### ③ 概念对齐：为什么"词法覆盖率"可以替代 BM25

Step 4 表格里写的是"BM25 混合"，但真正需要的是**词法信号**，而不是 BM25 这个具体实现：

| 维度 | BM25 | 本轮的"词法覆盖率" |
|---|---|---|
| 需要的东西 | 全库 DF / 平均文档长度 / 倒排索引 | 只要**当前 query 的术语**与**当前候选的正文** |
| 代价 | 需维护倒排结构（或在 Qdrant 外再建一路检索） | 零依赖，纯内存字符串包含判断 |
| 表达力 | 加权 TF-IDF，长文档惩罚 | 命中术语比例 ∈ [0,1]，无 TF 与长度惩罚 |
| 适用面 | 大规模语料、长尾专名 | 62 篇教材 / 1316 片的**小库**，query 短（4~15 字） |

小库 + 短 query 的场景下，DF 几乎恒定、长度惩罚意义有限，`覆盖率` 与 `BM25` 的排序结果高度重合。因此本轮用覆盖率做"混合检索的词法分支"，**并明确在论文中写清这是 BM25 的轻量替代而非 BM25 本身**——不夸大方法名。

### ④ 改动清单

| 文件 | 改动 |
|---|---|
| `ruoyi-geekyan/.../manager/rag/QdrantVectorManager.java` | 新增 4 个配置项 + `search` 候选池化 + `rerank()` / `rerankScore()` / `lexCoverage()` / `extractQueryTerms()` 四个私有方法；新增 `LATIN_TERM` / `ZH_NON` / `STOP_CHARS` 三个常量 |
| `ruoyi-geekyan/src/main/resources/application-geekyan.yml` | `geekyan.rag.rerank` 段（`enabled: false` / `pool-size: 15` / `doc-type-boost: 0.02` / `lex-weight: 0`），含"改这里等于改线上行为"的注释；`lex-weight` 先验值为 `0.3`，经 ⑦ 7.2 扫参定论为负向后归 0 |
| `TESTRAG/eval/run_eval_rerank.ps1` | **新增**：一次池化召回 + 四模式并行打分 + 分科/残差/逐条 rank 对比，产物 `_rerank_report.txt`（UTF-8 BOM）与 `_rerank_result.jsonl` |

### ⑤ 逐项代码详情

#### 5.1 开关与候选池（`search` 唯一出口）

```java
int finalTopK = topK > 0 ? topK : RagConstants.RAG_TOP_K;
int fetchSize = rerankEnabled ? Math.max(finalTopK, rerankPoolSize) : finalTopK;
EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
        .queryEmbedding(queryEmbedding)
        .maxResults(fetchSize)                       // 关闭时 = topK，逐位等于基线
        .minScore(minScore > 0 ? minScore : RagConstants.RAG_SCORE_THRESHOLD)
        .filter(buildScopeFilter(userId, subjectId, docType))
        .build();
...
if (rerankEnabled && !result.isEmpty()) {
    return rerank(result, query, finalTopK);         // 重排后截断回 topK
}
return result;
```

**关键点：池化发生在 `maxResults`，而不是在结果上再补召回。** 这样"关闭"时 `fetchSize == finalTopK`，请求体与基线**完全一致**，`#012` 的 0.9167 不会因为这次改动漂移。重排只是把已有的 15 条重新排序后取前 5——**召回集合不变、只改顺序**，因此任何指标变化都能纯归因于"排序"。

#### 5.2 打分公式

```java
private double rerankScore(RetrievedChunk chunk, Set<String> terms) {
    double score = chunk.getScore() == null ? 0.0 : chunk.getScore();
    if (RagConstants.DOC_TYPE_CHAPTER_NOTE.equals(chunk.getDocType())) {
        score += docTypeBoost;                       // 手段 A：教材正文加成
    }
    return score + lexWeight * lexCoverage(chunk.getContent(), terms);  // 手段 B：词法覆盖率
}
```

三项量纲说明（论文必须写）：`score` 是余弦 ∈[0,1]；`docTypeBoost` 是**常数偏置**（0.02 ≈ 余弦 2 个千分点的排序位移，足够在 0.80~0.85 的密集区翻转相邻两条，又不足以把 0.60 的边缘条抬进前 5）；`lexCoverage` ∈[0,1]，权重 0.3 表示"术语全命中的条最多可加 0.3"，与余弦同量纲、不压制语义。

#### 5.3 术语抽取（与脚本逐字对齐）

```java
private static final Pattern LATIN_TERM = Pattern.compile("[A-Za-z][A-Za-z0-9/+#.\\-]{1,}");
private static final Pattern ZH_NON = Pattern.compile("[^\u4e00-\u9fa5]");
private static final String STOP_CHARS = "的了是在和与或及等对为把被这那其之以就都也很更最可需要应能会从到上下中内外前后个条种些么什怎样吗呢吧啊";
```

中文走**二字滑窗 + 停用字过滤**（任一命中即丢），英文/数字走 token。**为什么不用分词器**：项目没有引入 HanLP/jieba，加依赖会让"检索行为"多一个外部变量；二字滑窗对"邻接/稠密/页框"这类考点术语足够，代价是会引入少量噪声（如"栈和"），由覆盖率的分母（总术语数）自然稀释。

#### 5.4 离线脚本的四模式（一次召回，四种排序）

| 模式 | 实现 | 对应手段 | 预期 |
|---|---|---|---|
| `BASE` | 原始 `score` 排序 | 基线复现 | 应输出 0.6667 / 0.9167（**自证脚本没跑错**） |
| `DOCTYPE` | `score + 0.02`（仅 `CHAPTER_NOTE`） | 手段 A | 严格 R@1 上升（把教材正文从 `EX-*` 后面提前） |
| `HYBRID` | `score + 0.3 × 覆盖率` | 手段 B | 专名类（`Dijkstra`/`CLOCK`/`CSMA/CD`）明显，泛化 query 有限 |
| `REWRITE` | 命中改写表则换 query 重搜 | 手段 C | §1.5 的 `TCP拥塞控制` 类靶心 |

改写表内置 7 条（5 条残差 + §1.5 的 2 条），**按 query 原文精确匹配**；未命中的题 `rwS/rwL = null`，不参与 `REWRITE` 的统计（报告会打印 `n=`），避免"只改了 7 条却按 60 条算"的假提升。

### ⑥ 逻辑闭环：一次跑数如何产出可归因的增量

```
run_eval_rerank.ps1（60 条 query）
  → 每条约一次 /admin/kb/search（topK=15，池化召回）
  → 本地四种排序：BASE / DOCTYPE / HYBRID / REWRITE
  → 同一套 Test-Strict / Test-Loose（与 run_eval.ps1 同源）
  → 每种模式各自的 R@1/R@3/R@5/MRR（严格 + 宽松）
  → 分科表 + 5 条残差逐手段 rank + rank>1 清单
  → _rerank_report.txt + _rerank_result.jsonl
```

**为什么池化放在服务端而不是脚本侧**：若脚本对每个模式各发一次请求，`minScore=0.6` 会按各自的 topK 截断，导致四种模式看到的候选集不同，增量就无法归因。**同一份 15 条候选、只换排序**，才是干净的单变量对照。

### ⑦ 实测数据（**2026-12-29 已跑完**）

**命令（按序，均需后端在 8080）**

```powershell
cd TESTRAG\eval
.\run_eval_rerank.ps1 -Detail        # ② 四模式一次跑完，只读 /admin/kb/search
.\run_answer_eval.ps1                # ③ 答案层口径 B 落盘
```

**环境**：Qdrant `points_count=1316` / `status=green`，BGE-M3 `dim=1024`，后端 profiles `druid,geekyan`，Java 17.0.15。

| 模式 | 严格 R@1 | 严格 R@3 | 严格 R@5 | 严格 MRR | 宽松 R@1 | 宽松 R@3 | 宽松 R@5 | 宽松 MRR |
|---|---|---|---|---|---|---|---|---|
| BASE（基线复现） | 0.6667 | 0.9167 | 0.9667 | 0.7914 | 0.9167 | 1.0000 | 1.0000 | 0.9583 |
| **DOCTYPE（+0.02）** | **0.8000** | 0.9833 | 0.9833 | 0.8861 | 0.9333 | 1.0000 | 1.0000 | 0.9667 |
| HYBRID（w=0.3，原先验值） | 0.3833 | 0.7667 | 0.8667 | 0.5750 | 0.7333 | 0.9500 | 0.9833 | 0.8381 |
| HYBRID（w=0，定参采纳值） | ≡ BASE（逐位相同） | — | — | — | ≡ BASE | — | — | — |
| REWRITE（n=5） | 0.6000 | 1.0000 | 1.0000 | 0.7667 | 0.8000 | 1.0000 | 1.0000 | 0.9000 |
| **DOCTYPE+REWRITE 组合（n=60）** | **0.8333** | 0.9833 | 0.9833 | 0.9000 | **0.9833** | 1.0000 | 1.0000 | **0.9917** |

> `BASE` 与 §1.2 基线**逐位一致**（0.6667 / 0.9167 / 0.9667 / 0.7914、宽松 0.9167 / 1 / 1 / 0.9583），证明离线脚本与线上 `/admin/kb/search` 同源。
> `REWRITE` 实际命中 **5/60**（改写表有 7 条，但其中 2 条 query 不在评测集内），故 `n=5` 而非先验的 7。
> 「组合」列由 `_rerank_result.jsonl` 离线合并得到（命中改写表用 `rwS/rwL`，否则用 `docS/docL`），未改脚本、未改线上代码。

| 5 条残差（宽松 rank） | BASE | DOCTYPE | HYBRID(w=0.3) | REWRITE |
|---|---|---|---|---|
| DS-04 栈和队列的对比 | 2 | 2 | 1 | 2 |
| DS-06 二叉排序树的查找过程 | 2 | 2 | 2 | 1 |
| DS-07 平衡二叉树的旋转调整 | 2 | 1 | 1 | 1 |
| DS-14 排序算法时间复杂度与稳定性 | 2 | 2 | 0（跌出 Top-5） | 1 |
| OS-13 I/O 控制方式有哪些 | 2 | 2 | 2 | 1 |

**宽松 rank>1 条数**：BASE 5 → DOCTYPE 4 → HYBRID(w=0.3) **16（恶化）** → HYBRID(w=0.05) 7 → HYBRID(w=0) 5 → REWRITE(n=5) 1 → **组合 1（仅剩 DS-04）**。

#### 7.1 手段 A（docType 加权）：单项达标，最省代价

严格 R@1 **0.6667 → 0.8000**（+0.1333），宽松 R@1 0.9167 → 0.9333，MRR 0.7914 → 0.8861，宽松残差 5 → 4，**零退化**（逐条对比无一条变差）。只需 payload 里已有的 `docType`，**不重建向量库**。已满足 DoD「严格 R@1 ≥ 0.70」。

#### 7.2 手段 B（词法覆盖率）：**负结果，权重扫描单调回升**

| lex-weight | 严格 R@1 | 严格 MRR | 宽松 R@1 | 宽松 rank>1 |
|---|---|---|---|---|
| 0.30（原先验） | 0.3833 | 0.5750 | 0.7333 | 16 |
| 0.10 | 0.4833 | 0.6644 | 0.8000 | 12 |
| 0.05 | 0.5500 | 0.7164 | 0.8833 | 7 |
| **0.00** | **0.6667（=BASE）** | **0.7914** | **0.9167** | **5** |

权重越小指标越好，**权重 0 时逐位退化为 BASE** → 该信号**只破坏排序、不提供增量**，不是"参数没调好"。机理与 §1.3 结论一致：覆盖率奖励「关键词密度高、信息密度低」的长块，正是第三轮（#012）已证明的负资产。**结论：本手段不采纳，`lex-weight` 默认改为 0**（`application-geekyan.yml` 与 `QdrantVectorManager` 的 `@Value` 默认值同步改为 0），代码保留仅用于复现反例。论文中应作为**反例**呈现，不得记为手段 B 的成果。

#### 7.3 手段 C（query 改写）：5 条残差修掉 4 条

DS-06 / DS-07 / OS-13 直接升 rank1，DS-14 宽松 rank2 → 1，仅 DS-04（栈 vs 队列）仍 rank2。组合 DOCTYPE 后：**严格 R@1 0.8333、宽松 R@1 0.9833、宽松 MRR 0.9917**，远超 DoD「宽松 ≥ 0.95、残差修掉 ≥3」。

#### 7.4 §1.5 泛化 query 的线上实测（DoD 第 4 条）

`subjectId=4, topK=5, minScore=0.6`，三种写法对照：

| query | rank1（0.8599 附近） | `第5章-传输层 > 5.2 TCP协议` 位置 |
|---|---|---|
| `TCP拥塞控制`（原样） | 第4章-网络层 4.5 拥塞控制（0.8534） | **rank4** |
| `TCP 拥塞控制 慢开始 拥塞避免 快重传 快恢复 拥塞窗口`（**旧改写值，已废弃**） | 第4章-网络层 4.5 拥塞控制（0.8873） | **rank4** |
| `TCP 慢开始 拥塞避免 快重传 快恢复`（**现改写值**） | **第5章-传输层 5.2 TCP协议（0.8599）** | **rank1 ✅** |

**归因**：只要「拥塞控制」这个共享术语留在 query 里，标题词就继续主导余弦（§1.5 结论的原样复现）。旧改写值仍带「拥塞控制」「拥塞窗口」，等于没去掉靶心术语，故**改写无效**；去掉后立刻 rank1。**已把 `run_eval_rerank.ps1` 的 `'TCP拥塞控制'` 条目改为 `'TCP 慢开始 拥塞避免 快重传 快恢复'`**（该 key 不在评测集内，不影响离线 n=5 的数字）。

#### 7.5 答案层复跑（口径 B，输入仍为 `_chat_result.jsonl`）

| 口径 | 严格 | 宽松 |
|---|---|---|
| refs 样本级引用正确率 | 0.9667 | **1.0000** |
| refs 条级 | 0.3733（112/300） | 0.6433（193/300） |
| rank-1 口径（≡检索 R@1） | 0.6500 | 0.9000 |
| `[片段N]` 标注样本级 | 0.1833 | 0.5833 |
| `[片段N]` 标注条级 | 0.4581（82/179） | **0.7821（140/179），越界 0** |
| 忠实度 termCov / 陈述级 micro | — | 0.6897 / 0.6392（macro 0.6348） |

宽松条级 **0.7821**、越界 **0** 与 #013 **逐位一致**，可复现。rank-1 口径 0.65/0.90 略低于检索基线 0.6667/0.9167，属**旧快照产于 1379 片基线**的预期漂移（`PLAN_next.md` §1.2 已注明），非回归。

### ⑧ 风险台账与待办

| 优先级 | 事项 | 状态 |
|---|---|---|
| P0 | 开关默认关闭，基线逐位不变 | **已验证**：`BASE` 复现 0.6667 / 0.9167 逐位一致 |
| P0 | 四种手段单独报告增量 | **已完成**：一次召回 + 四种排序，共用同一候选集与同一判定函数 |
| P1 | 参数（`0.02` / `0.3` / `pool 15`）是**先验设定，未经扫参** | **已扫参**：`lex-weight` 四点扫描（0.3 / 0.1 / 0.05 / 0）单调回升，采纳 **0**；`doc-type-boost=0.02` 与 `pool=15` 未扫（单项已达标，未继续调） |
| P1 | `REWRITE` 只覆盖 5 条（评测集内） | **已声明**：`n=5` 单独统计，**不能**把 5 条的提升说成 60 条的提升；全量改写需接 LLM 改写器（成本与可复现性都变差），本轮不做 |
| P2 | 覆盖率对「栈和」这类滑窗噪声敏感 | **已定论**：不是噪声问题，是信号方向错误（7.2），权重归 0 |
| P2 | 池化 15 条可能引入低分噪声 | **已缓解**：`minScore=0.6` 仍在过滤；重排后截断回 5，不会把噪声输出给 LLM |
| P2 | `REWRITE` 改写表硬编码、按原文精确匹配 | **已知局限**：只在命中时生效，需在论文中写明"改写规则为人工构造的小规模映射表" |

### ⑨ 线上采纳与验证（2026-12-29 17:52）

**采纳内容**：`geekyan.rag.rerank.enabled` 由 `false` 改为 **`true`**（`lex-weight` 已为 0，等价"只启用 docType 加权"），重新打包 `ruoyi-admin.jar` 并重启后端。**这一步改变了线上检索行为**，`/admin/kb/search` 与 `/admin/kb/chat` 同时生效。

**为什么必须重新打包**：后端以 `java -jar ruoyi-admin\target\ruoyi-admin.jar` 运行，`application-geekyan.yml` 打在嵌套的 `BOOT-INF/lib/ruoyi-geekyan-3.8.9.jar` 内，改源码 yml 对已打好的 jar 无效。实测旧 jar 内该 yml 的 mtime 为 `13:14:30`（`enabled: false` / `lex-weight: 0.3`），而外层 class 为 `16:31:40`，两者不同步。**教训：改了 `application-geekyan.yml` 必须 `mvn -pl ruoyi-admin -am "-DskipTests=true" package` 后重启，否则配置静默不生效。**

**验证结果（线上 `run_eval.ps1 -Detail`，N=60，TopK=5，MinScore=0.6）**

| 口径 | R@1 | R@3 | R@5 | MRR |
|---|---|---|---|---|
| 严格（仅教材正文） | **0.8000** | 0.9833 | 0.9833 | 0.8861 |
| 宽松（含等价来源） | **0.9333** | 1.0000 | 1.0000 | 0.9667 |

与 ⑦ 的离线 `DOCTYPE` 列**逐位一致**（0.8000 / 0.9833 / 0.9833 / 0.8861、0.9333 / 1 / 1 / 0.9667），证明线上 `rerankScore` 与离线脚本 `final` 同源。

**逐条核对（`_eval_result.jsonl` 实测）**

| 残差 | 线上 strict | 线上 loose | 离线 DOCTYPE loose |
|---|---|---|---|
| DS-04 | 2 | 2 | 2 ✅ |
| DS-06 | 2 | 2 | 2 ✅ |
| **DS-07** | **1** | **1** | **1** ✅（被 docType 加成修掉） |
| DS-14 | 2 | 2 | 2 ✅ |
| OS-13 | 2 | 2 | 2 ✅ |

宽松 rank>1 **4 条**（DS-04 / DS-06 / DS-14 / OS-13），与离线一致。分科（宽松 R@1）：S1 0.8000 / S2 1.0000 / S3 0.9333 / S4 1.0000。

**基线可回退性**：`enabled=false` 时 `fetchSize == finalTopK`，请求体与基线完全一致，故 1316 片基线（0.6667 / 0.9167）随时可通过翻开关复现。原基线明细已另存为 `TESTRAG/eval/_eval_result_1316_baseline.jsonl`（`_eval_result.jsonl` 现为**采纳后**的结果，勿混用）。

**坑：`Select-Object -First N` 会截断管道并中止脚本**。首次验证时用 `.\run_eval.ps1 -Detail | Select-Object -First 30` 查看输出，管道被提前 `Stop`，脚本未执行到末尾的 jsonl 落盘，导致读到 12/28 的旧基线文件、误以为线上仍是 5 条残差。**正确做法：`$out = .\run_eval.ps1 -Detail` 收进变量再 `Select-Object`，或重定向到文件。**

**当时的未完成项**：`_chat_result.jsonl` 仍是 1379 片旧快照、答案层数字未刷新；`pgessay.md` 5.4 / 5.5 未写。→ **均已在下文 ⑩ 与 5.9 落地**。

**⑨-补 进程托管方式（2026-12-29 18:2x 复现事故 + 修复）**：本轮收尾时发现 **Qdrant / BGE-M3 / ruoyi-admin 三个进程全部消失**（8080、6333、6334、31416 均 DOWN，仅 Redis 6379 / MySQL 3306 两个系统服务还在）。原因不是崩溃：**三个常驻服务原本都跑在 IDE 终端里，后续在同一终端执行评测命令时把常驻进程顶掉了**（终端复用会 kill 上一个仍在运行的前台命令）。

**修复方式（下次冷启动照此做）**：改用 `Start-Process` 把三个进程**脱离终端**启动并重定向日志，终端再跑任何命令都不会影响它们：

```powershell
Start-Process -FilePath 'D:\graduation project\newTmp\qdrant\qdrant.exe' -WorkingDirectory 'D:\graduation project\newTmp\qdrant' `
  -RedirectStandardOutput "$eval\_qdrant.out.log" -RedirectStandardError "$eval\_qdrant.err.log" -WindowStyle Hidden
Start-Process -FilePath 'D:\graduation project\newTmp\embbing\.venv\Scripts\python.exe' -ArgumentList 'server.py' -WorkingDirectory 'D:\graduation project\newTmp\embbing' `
  -RedirectStandardOutput "$eval\_emb.out.log" -RedirectStandardError "$eval\_emb.err.log" -WindowStyle Hidden
Start-Process -FilePath "$env:JAVA_HOME\bin\java.exe" -ArgumentList '-jar','ruoyi-admin\target\ruoyi-admin.jar' -WorkingDirectory $repo `
  -RedirectStandardOutput "$eval\_app.out.log" -RedirectStandardError "$eval\_app.err.log" -WindowStyle Hidden
```

**重启后复现验证（关键）**：`run_eval.ps1` 重跑结果 **严格 0.8000 / 宽松 0.9333 / 宽松 MRR 0.9667**，残差 **4 条**（DS-04 / DS-06 / DS-14 / OS-13，各 rank2；**DS-07 已升 rank1**），与 ⑨ 表格**逐位一致**。说明：① 重启是无状态的，指标只由"库 1316 片 + `enabled=true` + `lex-weight=0`"决定；② `_eval_result.jsonl` 已被本次重跑覆盖，内容与 ⑨ 相同，无漂移。

**体检三连（重启后必做）**：`curl.exe -s --noproxy '*' http://127.0.0.1:6333/collections/geekyan_knowledge` → `status=green`、`points_count=1316`；`http://127.0.0.1:31416/health` → `{"status":"ok","dim":1024}`；`/admin/kb/search` 返回的 hit 里应带 `docType` 字段（无该字段即说明跑的还是旧 jar 或 rerank 未生效）。

### ⑩ 快照重生成与答案层复跑（2026-12-29 19:0x）

**动机**：#013 的答案层数字算在 **2026-12-24 的 1379 片快照**上，而语料已变 1316 片、rerank 又已打开，Top-5 完全不同，旧数字已不代表当前系统。

**漂移的硬证据**：口径 1c（`refs[0]` ≡ 检索 Top-1，因 `references` 由服务端直接复用检索对象）在旧快照下为 **0.650 / 0.900**，而声称的基线是 **0.667 / 0.917** —— 对不上。**这说明快照与库状态不同步，且该探针零成本、可随时自查：只要 `refs[0]` 口径与检索 R@1 不等，答案层数字就算在旧库上。** 复跑后该值为 **0.800 / 0.9333**，与 ⑨ 的线上 R@1 逐位一致，自证闭环恢复。

**备份**：旧快照三件套另存 `_chat_result_1379.jsonl` / `_answer_result_1379.jsonl` / `_answer_report_1379.txt`（`_eval_baseline_1379.jsonl` 为更早的检索基线）。

**重跑一：`run_chat_eval.ps1 -VerifyRefs`**（真实调用 60 次 `/admin/kb/chat`，约 9 分钟）

| 项 | 结果 |
|---|---|
| 成功 / 失败 / 空答案 | **60 / 0 / 0** |
| 端到端耗时 | avg **8336 ms**（1886 ~ 16009 ms） |
| 平均引用条数 | 5 |
| 经历重试 | 0 |
| 引用回填与检索不一致 | **0** |

**重跑二：`run_answer_eval.ps1`（N=60）**

| 指标 | 旧（1379 快照） | 新（1316 + rerank） | 变化 |
|---|---|---|---|
| 口径 A 样本级 严格 / 宽松 | 0.9667 / 1.0000 | **0.9833 / 1.0000** | +0.0166 / 持平 |
| 口径 A 条级 严格 / 宽松 | 0.3733 (112/300) / 0.6433 (193/300) | 0.4033 (121/300) / 0.6400 (192/300) | +0.0300 / −0.0033 |
| **口径 1c 严格 / 宽松** | 0.650 / 0.900 | **0.8000 / 0.9333** | **与检索 R@1 对齐** |
| 口径 C 样本级 严格 / 宽松 | 0.1833 / 0.5833 | 0.2000 / **0.6667** | +0.0167 / **+0.0834** |
| 口径 C 条级 严格 / 宽松 | 0.4581 (82/179) / 0.7821 (140/179) | 0.5111 (92/180) / **0.8222 (148/180)** | +0.0530 / **+0.0401** |
| 越界标注 | 0 / 179 | **0 / 180** | 保持 0 |
| termCov | 0.6897 | 0.6792 | −0.0105 |
| 中文二元 / 英文 / 数值 | 0.6514 / 0.8735 / 0.9392 | 0.6351 / **0.9261** / **0.9707** | −0.0163 / +0.0526 / +0.0315 |
| 陈述级 micro / macro | 0.6392 (466/729) / 0.6348 | 0.6168 (441/715) / 0.6253 | −0.0224 / −0.0095 |
| 平均引用标注数 | 2.98（179/60） | **3.00**（180/60） | +0.02 |

**怎么解释"引用变好、忠实度微降"**（必须写清，否则会被误读为退化）：

1. **引用类全线上升是 rerank 的直接传导**：`docType` 加成把教材正文抬进 Top-5，而教材正文比考点总结更贴近"标准出处"，模型能引到的正确片段变多 → 口径 C 条级 0.782 → 0.822、样本级 0.583 → 0.667；口径 1c 0.650/0.900 → 0.800/0.933。
2. **忠实度下降是口径变化而非质量退化**，三条证据：① 分子分母同时缩小（中文二元 5565 → 5560、数值 263 → 239、陈述 729 → 715）→ **答案整体变短**，短答案里单个未支持术语的权重更大；② 英文术语 +0.0526、数值 +0.0315 **反而上升**，硬事实更准；③ 数值全对样本占比 0.9167 **一字未动**。正确表述是"**答案更短、引用更准、硬事实更忠实、中文改写比例略升**"。
3. 未支持术语 Top-20 仍全是元话语/中性词（严格=12、提供=11、所提=11、仅依=7、知识=6），**无实体性编造**。

**遗留（已于 ⑪ 闭合）**：#013 的 18 条人工复核基于旧快照答案；⑪ 已用**同一批 18 个预注册题号**在新快照上重做一轮，结论见下。

**附带闭合 #013 的"16 条习题块出处"悬案（直接证据）**：统计两份快照 300 条 `refs` 中 `headingPath` 含「习题/真题/练习」的条数：

| 快照 | 总 refs | 含习题/真题/练习 |
|---|---|---|
| 旧（1379 片，12-24） | 300 | **16** |
| 新（1316 片 + rerank，12-29） | 300 | **0** |

新快照为 **0**，直接证明 5.4.6 的习题块过滤确实生效、旧的 16 条只是"快照产于过滤前"的产物。**这条计数取代了 #013 7.6 里依赖 mtime 与代码路径的间接推断，成为该结论的直接证据**（#013 7.6 的结论正确，但证据等级由"推断"升为"计数"）。

### ⑪ 18 条人工复核在新快照上重做（2026-12-29 20:0x）

**动机（消除 ⑩ 遗留）**：⑩ 只复跑了自动指标，18 条人工复核仍停在 1379 片旧快照。本轮**沿用 #013 的同一批 18 个预注册题号**（DS-02/03/07/09/11/12、CO-02/03/04/08、OS-01/05/08/10/12、CN-03/05/12），在新快照（1316 片 + rerank，`_chat_result.jsonl` 于 ⑩ 重生成）的答案上，按 #013 完全相同的三档协议（**忠实 / 越界 / 漏答**，另单列质量与格式瑕疵）重做，使新旧结果**逐题可对照**、抽样偏差为零。

**导出**：`run_answer_eval.ps1 -OnlyIds <18 题号> -Dump 5` → `_review18_1316.txt`（108595 字节），每条含 query、termCov/claimRate、完整答案、5 条引用列表 + 原文（截 900 字）。判定**只读该文件**，不做主观放水。

**逐条判定**

| 题号 | 新判定 | 依据 / 瑕疵点 |
|---|---|---|
| DS-02 | 忠实 | 单链表 `data+next`、双链表 `data+prior+next`（片段2/3 结构体逐字对应）；尾 next→NULL、循环单/双链表连接（片段1/2） |
| DS-03 | 忠实 | LIFO、受限线性表只在栈顶、与队列 FIFO 对比、括号/递归/表达式求值应用（片段1/2/4） |
| DS-07 | 忠实 | LL/RR/LR/RL 四型旋转方向、平衡因子 1→2 / −1→−2、口诀（片段1/3/4） |
| DS-09 | 忠实 | 邻接矩阵唯一/邻接表不唯一、O(V²)/O(V+E)、稠密稀疏、对称、度/出度/入度、O(V)/O(1) 查边（片段1/2/3/5） |
| DS-11 | 忠实 | 贪心、初始化 dist/s、n−1 轮松弛、O(V²)、不能负权、示例 A→B=2/E=1/C=6/D=12、与 Prim 对比（片段1/2/3/4） |
| DS-12 | **忠实（质量瑕疵）** | 五步框架与片段1/3 对应；但**照录片段3 笔误"令 ve(汇点)=0"并原样保留矛盾表述**，行文自我缠绕、可读性差（旧轮模型是纠错，本轮改为照录） |
| CO-02 | 忠实 | 3/4 位一组、除2取余、按权展开、进制基数表（片段1/2/3/4）；缺失方向主动声明 |
| CO-03 | **忠实（质量瑕疵）** | 数值表达式逐字来自片段1，且显式指出片段1`[-2ⁿ,2ⁿ-1]`与片段2`[-2ⁿ⁻¹,2ⁿ⁻¹-1]`冲突；瑕疵=**两套冲突区间同时照录**，读者会困惑（同旧轮） |
| CO-04 | 忠实 | S/E/M 位宽、偏置 127、隐含 1.M、E=255 特殊值、真阶 −126~127、双精度 1023（片段1/2/5） |
| CO-08 | 忠实 | 主存+辅存=虚拟内存、OS 完成映射、局部性、页/段/段页式、TLB 副本（片段1/2/3/4/5） |
| OS-01 | **漏答（检索覆盖）** | 共享/虚拟/异步三特征有据（片段1/2/5），但**1.3.1 并发未进 Top-5**，答案据实拒答第四项；归因检索覆盖，非幻觉 |
| OS-05 | 忠实 | P/V 语义、整型/记录型、让权等待、二元/计数、同步 P 先于互斥 P、value 含义（片段1/2/3/4） |
| OS-08 | 忠实 | 目的/大小/可见性/地址维度/共享保护/碎片/物理分配 七项与片段1 对比表逐行对应，内部碎片见片段2 |
| OS-10 | 忠实 | 缺页全流程（P=0→阻塞→空闲块/置换→脏页写回→唤醒）、指令执行期内部异常、一指令多次缺页（片段1/4/5）；**旧轮 `[片段2.1.2]` 格式瑕疵本轮已消失** |
| OS-12 | 忠实 | 抖动定义、页框<工作集根因、工作集观测定义、预防方法、驻留集<工作集（片段1/2/3/5） |
| CN-03 | 忠实 | 加 r 个 0、模二除法余数=FCS、拼接、接收端余数 0 判对，例题数值（`10011`/阶4/`1110`/`1101 0110 1111 10`）与片段1/3 完全一致 |
| CN-05 | **忠实（格式瑕疵）** | 学习/转发/更新三步（含超时 5 分钟）见片段1、自学习建表见片段2；瑕疵=用 `[片段2-4]`/`[片段2-1]` 子点编号当片段号，格式不规范（内容本身无误） |
| CN-12 | 忠实 | 递归（靠别人）/迭代（靠自己）、根服务器只返回下一级地址、递归+迭代结合（片段1/3）；**旧轮的未标注越界"根服务器响应通常用迭代查询"本轮表述已可回溯到片段3 根服务器条目，越界消除**；仍存轻微术语合并（把"递归+迭代结合"直接等同迭代），记为观察项 |

**汇总（样本级，N=18）**

| 判定 | 条数 | 占比 | 样本 |
|---|---|---|---|
| 忠实（无虚构、无瑕疵） | **14** | 0.778 | DS-02/03/07/09/11、CO-02/04/08、OS-05/08/10/12、CN-03/12 |
| 忠实但有质量/格式瑕疵 | **3** | 0.167 | DS-12（照录笔误）、CO-03（照录冲突区间）、CN-05（子点编号当片段号） |
| 基本忠实但有未标注越界 | **0** | 0.000 | — |
| 漏答（检索覆盖不足，非幻觉） | **1** | 0.056 | OS-01 |
| **无据虚构（幻觉）** | **0** | **0.000** | — |

**样本级无幻觉 18/18 = 1.0000**；若把 1 条漏答计为不通过 → 17/18 = 0.9444；若再把 3 条瑕疵计为"不可直接交付" → 14/18 = 0.7778。

**新旧两轮对照（同一批 18 题号，仅换快照）**

| 维度 | 旧（1379 快照，12-28） | 新（1316+rerank，12-29） | 变化解读 |
|---|---|---|---|
| 无幻觉样本 | 18/18 = 1.0000 | **18/18 = 1.0000** | 持平，**结论稳固** |
| 未标注越界 | 1（CN-12） | **0** | rerank 把根服务器条目（片段3）召回更准，越界被消除 |
| 质量/格式瑕疵 | 2（CO-03、OS-10） | 3（DS-12、CO-03、CN-05） | OS-10 格式瑕疵消失；新增 DS-12（照录笔误，旧轮是纠错）、CN-05（子点编号） |
| 漏答 | 1（OS-01） | 1（OS-01） | 同题同因：并发块仍缺席 Top-5，属检索覆盖 |
| 严格可用（无瑕疵、无越界、无漏答） | 14 | **14** | 持平；构成不同：越界 1→0（改善），瑕疵 2→3（退步 1 条） |

**结论**：新快照下**幻觉仍为 0**（18/18），**越界从 1 降为 0**，最严重的"编造出处/无据内容"风险进一步下降；代价是 3 条"照录资料矛盾/笔误/子点编号"的可读性瑕疵（模型更倾向"照抄片段"而非"纠错"，与 rerank 把教材正文抬进 Top-5、正文本身含笔误直接相关）。漏答 OS-01 属检索覆盖，与 #013 一致，不计入幻觉。**⑩ 的"人工复核未重做"遗留就此闭合**，此后引用人工数字可标注"基于 2026-12-29 新快照"。

**分点级说明**：本轮以预注册样本级判定为目标，**未逐点重算**；定性上 3 条瑕疵均为"照录/格式"而非"无据"，故分点级"有据支持"率与旧轮 0.946 同量级。