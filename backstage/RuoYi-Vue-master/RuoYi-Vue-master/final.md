# 原神 Agent 从 0 到 1 · 我的学习笔记

> 这份不是写给别人的文档，是写给我自己的钩子。
> 我翻到哪一段，应该能立刻想起：我当时卡在哪、我以为是什么、后来想通了什么。

---

## 怎么用这份笔记

- 第一遍看**分支地图**，把五个 commit 的顺序记住，剩下的都挂在这条线上。
- 想知道"这一支到底写了什么"，看**第一部分**：目录结构 + 方法声明 + 闭环。
- 想找回"当时那个卡点"，看**第二部分**十节课，每节都是同一个骨架。
- 忘了某个框架是干嘛的，翻**附录一**。

---

## 分支地图

五个 commit，一条线，每一支只解决一个问题。

| 顺序 | 分支 | commit | 这一支干的事 | 我当时卡的点 |
|---|---|---|---|---|
| 0 | master（`agentL`） | `de8f282` | CLI 聊天，内存数组当记忆 | "它怎么不记得上一句？" |
| 1 | `agentCS` | `122cf6e` | 搬上 HTTP，自己发 token，会话放内存 | "终端能跑，浏览器怎么连？" |
| 2 | `SqlitAgent` | `b4c3e67` | 换 SQLite + Drizzle，认证换 better-auth | "重启一次全没了，这能叫服务？" |
| 3 | `loopAgent` | `e458a90` | 工具循环加刹车、补三张资料表、工具结果落库 | "它要是一直调工具，我这服务不就挂那了？" |
| 4 | `ContextAgent` | `36ea590` | 上下文压缩，历史太长时先收成摘要 | "聊到三十轮，token 账单开始肉疼" |

```
de8f282 master / agentL
   │  CLI：readline 收问题 → reply → 内存数组
   ▼
122cf6e agentCS
   │  + auth/tokens.ts（自己发 UUID token）
   │  + sessions/（内存会话）
   │  + http/server.ts（Hono + streamSSE）
   ▼
b4c3e67 SqlitAgent
   │  + db/（better-sqlite3 + drizzle）
   │  + auth/auth.ts（better-auth 替掉自己发的 token）
   │  - 删 auth/tokens.ts、sessions/
   ▼
e458a90 loopAgent
   │  + chats/turn.ts（把 turn 逻辑从 server 里拆出来）
   │  + db/seed.ts、三张资料表、四个工具
   │  + maxSteps 刹车
   ▼
36ea590 ContextAgent
   │  + compress()（keep=6，切口避开 tool）
   │  + SSE "summarize" 事件
```

另外两个目录不是分支：

- `genshin-agent-master`：老师的最终答案，用来对答案的。
- `node-ipc-demo`：MCP 之前的预热，父子进程用 stdio 说话。

---

## 文件是第几支冒出来的（一眼看堆积）

上面那张图是"每支加了什么"，这张表是反过来查："这个文件我是哪一步才写的？"

| 文件 / 目录 | 第一次出现 | 后面怎么变的 |
|---|---|---|
| `src/index.ts` | master | CLI `readline` 死循环 → SqlitAgent 换成 `serve({ fetch: app.fetch, port })` |
| `src/agents/chat.ts` | master | 一路留到最后，没删也没改多少 |
| `src/agents/tool-agent.ts` | master | 每一支都在动：加 `onDelta` → 加 `onMessage` → 加 `maxSteps` → 加 `compress` |
| `src/agents/tool-agentOpenSDK.ts` | master | 对比用；老师版删了 |
| `src/tools/indexOpenSDK.ts` | master | 同上 |
| `src/memory/full-history.ts` | master | 一个内存数组；SqlitAgent 之后**没人调了但一直没删** |
| `src/models/deepseek.ts` | master | 只有这一处跟模型说话；参数一路加：`tools?` → `onDelta?` |
| `src/prompts/system.ts` | master | 没动过 |
| `src/utils/logger.ts` | master | 没动过；`logLine` 一直往根目录 `log.txt` 追加 |
| `src/tools/get-character.ts` | master | 一开始直接 `fetch gi.yatta.moe`，loopAgent 改成查本地表 |
| `src/types.ts` | agentCS | 不借 SDK 的类型了，自己定义 `Message` / `ToolDefinition` |
| `src/auth/tokens.ts` | agentCS | **只在 agentCS 活了一支**，SqlitAgent 被 better-auth 替掉 |
| `src/sessions/store.ts` + `src/sessions/turn.ts` | agentCS | 只在 agentCS；SqlitAgent 改名成 `chats/` |
| `src/http/server.ts` | agentCS | 改动最狠的文件，每一支都重写一遍 |
| `src/env.ts` | SqlitAgent | `process.loadEnvFile()` 把 `.env` 灌进 `process.env` |
| `src/auth/auth.ts` | SqlitAgent | `betterAuth({ drizzleAdapter, emailAndPassword, plugins: [bearer()] })` |
| `src/db/index.ts` + `src/db/schema.ts` | SqlitAgent | schema 到 loopAgent 才补齐五张资料表 |
| `src/chats/store.ts` | SqlitAgent | 函数名没变，底下从 `Map` 换成 SQL |
| `src/chats/turn.ts` | loopAgent | 从 `server.ts` 的 `messageTurn` 里拆出来 |
| `src/db/seed.ts` | loopAgent | 灌初始数据，全靠 `onConflictDoNothing()` 才敢每次启动都跑 |
| `src/tools/get-weapon.ts` / `get-artifact.ts` / `get-yatta.ts` / `yatta.ts` | loopAgent | 工具从一个变四个 |
| `src/client.ts` | 老师版 | 我还没写：手写 SSE 解析 + 打字机 |
| `drizzle/`（迁移三件套） | SqlitAgent | 0000 建认证表 → 0001 建资料表 → 0002 只改了索引名 |

记这张表的诀窍：**只有 `tools/` 和 `db/` 是"往上长"的，`http/` 和 `agents/` 是"反复重写"的。**

---

# 第一部分 五个快照的档案

每一支我按同样的四件事写：**目录结构 → 方法声明 → 逻辑闭环 → 技术栈**，最后加一条"这一支的坑"。

---

## 0. `de8f282`（`agentL`）—— 一切的起点

### 这一支解决了什么

让模型能回答原神问题，并且能"查"一个本地工具。仅此而已，全部跑在终端里。

### 目录结构

```
src/
├── agents/
│   ├── chat.ts              ← 纯聊天，不带工具
│   ├── tool-agent.ts        ← 手写 while 工具循环（主角）
│   └── tool-agentOpenSDK.ts ← 用 SDK 的 runTools，黑盒版
├── memory/
│   └── full-history.ts      ← 内存数组，就是"记忆"
├── models/
│   └── deepseek.ts          ← 唯一跟模型说话的地方
├── prompts/
│   └── system.ts            ← 一句系统提示词
├── tools/
│   ├── get-character.ts     ← 一个工具：查角色
│   ├── index.ts             ← 工具注册表 + runTool
│   └── indexOpenSDK.ts      ← 给 runTools 用的另一份注册表
├── utils/
│   └── logger.ts            ← logLine / logRound / log / logAnswer
└── index.ts                 ← CLI 入口，readline 死循环
```

### 方法声明

| 文件 | 声明 | 干什么 | 谁调它 |
|---|---|---|---|
| `models/deepseek.ts` | `type Message = OpenAI.Chat.ChatCompletionMessageParam` | 直接用 SDK 的消息类型 | 全项目 |
| | `type ToolDefinition = OpenAI.Chat.ChatCompletionFunctionTool` | 工具的模具 | tools/* |
| | `callModel(messages, tools?)` | 发请求、收流、拼回完整 message；这一支的打字机是直接 `process.stdout.write`，**还没有 `onDelta`** | agents/* |
| | `callModelByRunTools(messages, tools)` | SDK 黑盒，`await runner.finalMessage()` 拿整条消息，顺带打 `totalUsage()` | tool-agentOpenSDK |
| `agents/chat.ts` | `reply(question, histories)` | 拼 `[system, ...histories, user]` 后调模型 | index.ts（早期） |
| `agents/tool-agent.ts` | `reply(question, histories)` | `while(true)` 调模型→执行工具→回灌 | index.ts |
| `agents/tool-agentOpenSDK.ts` | `reply(question, histories)` | 调 `callModelByRunTools` | 对比用 |
| `tools/index.ts` | `tools` | `allTools.map(t => t.definition)` | reply |
| | `runTool(name, args)` | 按名字找到模块，调它的 `run` | reply |
| `tools/get-character.ts` | `definition` | name / description / parameters | 注册表 |
| | `run(args: { name })` | 直接 `fetch("https://gi.yatta.moe/api/v2/chs/avatar")` 再按名字筛，这一支还没有本地表 | runTool |
| `memory/full-history.ts` | `memory.load()` / `memory.save(msg)` | 读/写那个内存数组 | index.ts |
| `utils/logger.ts` | `logLine(text)` | 往日志文件追加一行 | 各处 |
| | `logRound(round, input)` / `logAnswer(answer)` / `log(...args)` | 终端日志 | index.ts |
| `index.ts` | 无导出 | `rl.question` 死循环 + `memory.save` | 进程入口 |

### 逻辑闭环

```
终端输入 "钟离的圣遗物怎么配"
   │
   ├─ memory.save({role:"user", content:input})
   ├─ reply(input, memory.load())
   │     messages = [system, ...histories]
   │     ┌──────────── while(true) ────────────┐
   │     │ callModel(messages, tools)          │
   │     │ messages.push(answer)               │
   │     │ 没有 tool_calls？→ return content   │
   │     │ 有？→ for call of tool_calls:       │
   │     │        runTool(name, args)           │
   │     │        push {role:"tool",           │
   │     │              tool_call_id: call.id}  │
   │     └──────── 回到 while 顶部 ─────────────┘
   └─ memory.save({role:"assistant", content:answer})
```

闭环的关键就一句：**模型不会自己查，它只会"要求"你查；查完的东西必须由我包装成 `role:"tool"` 塞回去，它才看得见。**

### 技术栈

| 东西 | 用途 |
|---|---|
| TypeScript + `tsx` | `npm start` 就是 `tsx src/index.ts`，不编译直接跑（注释里我写的是 `bun ./src/index.ts`，跑起来其实是 tsx） |
| `openai` SDK | `baseURL` 指向 `https://api.deepseek.com` |
| `node:readline/promises` | 终端一问一答 |
| 无 Web 框架 | 这一支根本没有 HTTP |

### 这一支的坑

- **`runTools` 是黑盒**：`await runner.finalMessage()` 要等整段生成完才返回，中间一个字都拿不到，做不了打字机。这就是为什么我要手写 `while`。
- **`tool-agent.ts` 的 `question` 参数其实没用上**：函数体里只拼了 `[system, ...histories]`，问题能进来是因为 `index.ts` 先 `memory.save({role:"user"})` 再 `reply`。`chat.ts` 那份反过来是自己拼 `question`——两份长得像，行为不一样，别记混。
- **OpenSDK 那版 `reply` 返回的是 `Message` 对象，不是字符串**。它跟 `index.ts` 里 `memory.save({role:"assistant", content: answer})` 期待的类型对不上，所以只能当"对比实验"，不能直接替换。
- **`while(true)` 没有刹车**：模型犯傻就一直转，这一支没有 `maxSteps`。
- **记忆是内存数组**：进程一退出，全没。

> 一句话记住：模型是无状态的，记忆是我在每次请求里重新打包进去的。

---

## 1. `agentCS`（`122cf6e`）—— 搬上 HTTP

### 这一支解决了什么

从"终端里的一个函数"变成"浏览器能连的服务"。为此必须补三样东西：**鉴权、会话、流式**。

### 目录结构

```
src/
├── agents/
│   ├── chat.ts
│   ├── tool-agent.ts        ← 签名变了：reply(histories, onDelta?)
│   └── tool-agentOpenSDK.ts
├── auth/
│   └── tokens.ts            ← 新增：自己发 token
├── sessions/                ← 新增：会话从"内存数组"升级成"内存会话表"
│   ├── store.ts
│   └── turn.ts
├── http/
│   └── server.ts            ← 新增：Hono + SSE
├── memory/
│   └── full-history.ts      ← 还在，但已经不是主角了
├── models/deepseek.ts       ← callModel 多了 onDelta
├── prompts/system.ts
├── tools/（get-character + index + indexOpenSDK）
├── types.ts                 ← 新增：Message / ToolDefinition 自己定义，不再借 SDK
├── utils/logger.ts
└── index.ts                 ← 起服务
```

### 方法声明

| 文件 | 声明 | 干什么 |
|---|---|---|
| `auth/tokens.ts` | `login(userId: string)` | `crypto.randomUUID()` 造 token，存进 `Map<token, userId>` |
| | `userIdOf(token: string)` | 反查，查不到返回 `null` |
| `sessions/store.ts` | `type Session = { id, userId, running }` | 会话的形状 |
| | `ensureUser(userId)` | 没这个人就先建 |
| | `openSession(userId)` | 新建会话，返回 id |
| | `getSession(userId, sessionId)` | 查 + 越权判断（返回 `"forbidden"` / `null` / Session） |
| | `listSessions(userId)` | 列这个人的会话 |
| | `append(userId, sessionId, message)` | 追加一条消息 |
| | `load(userId, sessionId)` | 读出全量历史 |
| | `nextSeq(session)` | 给 SSE 事件编号，前端靠它排序 |
| | `startSessionTurn(userId, sessionId?)` | 上锁：`busy` / `forbidden` / `missing` / `ok` |
| | `finishSessionTurn(...)` | 解锁 |
| `sessions/turn.ts` | `runTurn(userId, sessionId, text, send)` | 一轮对话的完整流程 |
| `http/server.ts` | `app = new Hono()` | 应用实例 |
| | `POST /login` | 收 `{userId}`，发 token |
| | `app.use("*", ...)` | 鉴权中间件：`Bearer` 切片 → `userIdOf` → `c.set("userId")` |
| | `GET /sessions` | 列会话 |
| | `POST /messages` / `POST /sessions/:id/messages` | 两条入口，都进 `messageTurn` |
| | `messageTurn(c, sessionId?)`（内部） | 校验 → 上锁 → `streamSSE` |
| `models/deepseek.ts` | `callModel(messages, tools?, onDelta?)` | 流式时每片调 `onDelta` |
| `agents/tool-agent.ts` | `reply(histories, onDelta?)` | 不再接 `question`，历史里已经含最新问题 |
| `types.ts` | `Message` / `ToolDefinition` | 自己定义，不依赖 SDK 类型 |

### 逻辑闭环

```
浏览器 POST /login {userId}
   │  tokens.login → Map 里塞 {uuid → userId}
   ▼
浏览器 POST /messages   Authorization: Bearer <uuid>
   │
   ├─ app.use("*")  ── 这一关在 /login 下面，所以登录不用安检
   │     header.slice("Bearer ".length) → userIdOf(token)
   │     查不到 → 401，请求就地终止（后面的接口根本看不到它）
   │     查到 → c.set("userId", userId)
   ├─ messageTurn：startSessionTurn 上锁（同一会话不许并发）
   └─ streamSSE：
         event "session"  → {sessionId}
         runTurn(...) → reply(histories, onDelta)
                onDelta → void send("token", {seq, text})
         event "done"     → {seq, text: 完整答案}
         finally → 解锁
```

### 技术栈

| 东西 | 用途 |
|---|---|
| Hono | 路由 + 中间件（洋葱模型） |
| `hono/streaming` 的 `streamSSE` | 长连接，边生成边推 |
| `crypto.randomUUID()` | 原生 API，不引第三方库 |
| `Map` | token 表、会话表，全在内存 |

### 这一支的坑

- **`app.use("*")` 的顺序就是一切**。`/login` 写它上面才不用安检；写下面就是"要登录才能登录"，死循环。
- **鉴权中间件里 `return c.json(...)` 之后不能再 `await next()`**。return 就是终止，后面的业务接口一个都执行不到。
- **token 存在 `Map` 里**：服务一重启，所有人掉线。我当时觉得"能跑就行"，这一支就是在这里埋的雷。
- **SSE 事件名是 `session`**：后来换成 `chat` 了，看老代码别懵。

> 一句话记住：Hono 的中间件不是"装饰"，是**顺序**；谁写在上面谁先过。

---

## 2. `SqlitAgent`（`b4c3e67`）—— 把记忆落到磁盘

### 这一支解决了什么

两件让我难受的事：重启丢历史、重启丢登录。全部搬进 SQLite，认证交给 better-auth。

### 目录结构

```
src/
├── agents/（chat / tool-agent / tool-agentOpenSDK）
├── auth/
│   └── auth.ts              ← 新增：better-auth 实例
├── chats/                   ← 替换 sessions/
│   └── store.ts             ← 同名函数，但底下换成 SQL
├── db/                      ← 全新
│   ├── index.ts             ← 开库、drizzle 实例、跑 migrate
│   └── schema.ts            ← 表的"模具"
├── env.ts                   ← 新增：读 .env
├── http/server.ts           ← 重写：cors + /api/auth/* + 鉴权
├── memory/full-history.ts   ← 留着，没人用了
├── models/deepseek.ts
├── prompts/system.ts
├── tools/（还是只有 get-character）
├── types.ts
├── utils/logger.ts
└── index.ts
```

注意：**没有 `chats/turn.ts`**。这一支的 `runTurn` 逻辑是内联在 `server.ts` 的 `messageTurn` 里的，还没拆出来。

### 方法声明

| 文件 | 声明 | 干什么 |
|---|---|---|
| `db/schema.ts` | `user` / `session` / `account` / `verification` | 这四张是 better-auth 要的，字段名不能自己乱起 |
| | `chats`（id, user_id, created_at） | 会话表 |
| | `chatMessages`（id 自增, chat_id, body, created_at） | **整条 Message 存成 JSON 字符串**，不做字段拆解 |
| | `schema = { ... }` | 打包给 drizzle 用 |
| `db/index.ts` | `const sqlite = new Database("agent.sqlite")` | 同步驱动，开库 |
| | `db = drizzle(sqlite, { schema })` | ORM 实例 |
| | `migrate(db, { migrationsFolder: "./drizzle" })` | 启动时把没跑过的 SQL 跑一遍 |
| | `export default db` | 全局唯一入口 |
| `env.ts` | 无导出，顶层执行 | `process.loadEnvFile()`，把 `.env` 注入 `process.env` |
| `auth/auth.ts` | `auth = betterAuth({...})` | `drizzleAdapter` + `emailAndPassword` + `bearer()` |
| `chats/store.ts` | `type Chat = { id, userId, running }` | |
| | `openChat(userId)` | `db.insert(chats)` |
| | `getChat(userId, chatId)` | `null` / `"forbidden"` / Chat |
| | `listChats(userId)` | 顺带取每条会话的第一句当 preview |
| | `load(userId, chatId)` | `JSON.parse(row.body)` 还原成 Message[] |
| | `append(userId, chatId, message)` | `JSON.stringify(message)` 存进去 |
| | `startChatTurn(userId, chatId?)` | 上锁 + 判断 `busy` / `forbidden` / `missing` |
| | `finishChatTurn(chatId)` | 解锁 |
| | `running = new Map<string, boolean>()`（内部） | 锁还是内存的，**这是这一支的遗留问题** |
| `http/server.ts` | `app = new Hono<Env>()` | |
| | `cors({ origin: o => o, credentials: true, allowHeaders: [...] })` | 回显来源，允许带 Cookie |
| | `app.on(["GET","POST"], "/api/auth/*", c => auth.handler(c.req.raw))` | **必须排在鉴权之前** |
| | `app.use("*", ...)` | `/api/auth` 前缀直接放行；其余走 `auth.api.getSession` |
| | `GET /chats` / `GET /chats/:id/messages` | 列表 / 历史 |
| | `POST /messages` / `POST /chats/:id/messages` | 两条入口 |
| | `messageTurn(c, chatId?)`（内部） | 校验 → 上锁 → `streamSSE` → 内联跑 `reply` |
| `models/deepseek.ts` | `callModel(messages, tools?, onDelta?)` | |
| | `callModelByRunTools(messages, tools)` | 对比用的黑盒版还留着 |
| `agents/tool-agent.ts` | `reply(histories, onDelta?, onMessage?)` | **多了 `onMessage`**：每产出一条完整消息就落库 |

### 逻辑闭环

```
注册/登录
   POST /api/auth/sign-up/email  ─┐
   POST /api/auth/sign-in/email   ├→ better-auth 自己写 user / session / account
   响应头 set-auth-token          ─┘   （bearer 插件给的）

发消息
   POST /messages   Cookie: session=...   或   Authorization: Bearer ...
   │
   ├─ cors 中间件：回显 Origin、允许 credentials
   ├─ /api/auth/* 转发给 auth.handler（在鉴权之前）
   ├─ 鉴权中间件：auth.api.getSession({ headers: c.req.raw.headers })
   │      两个都认：Cookie 是浏览器自动带的，Bearer 是 bearer() 插件开的
   │      没有 session → 401
   ├─ startChatTurn：先查 chats 表确认归属，再上 running 锁
   └─ streamSSE：
         event "chat" → {chatId}
         内联跑 reply(histories, onDelta, onMessage)
              onDelta   → 推 token
              onMessage → append(...) 落库
         event "done"
         finally → finishChatTurn
```

### 技术栈

| 东西 | 用途 |
|---|---|
| `better-sqlite3` | **同步**驱动，`db.select().all()` 直接返回结果，不用 await |
| `drizzle-orm` | 把 TS 表结构翻译成 SQL |
| `drizzle-kit` | `db:generate` 生成迁移 SQL + 快照 |
| `better-auth` + `drizzleAdapter` + `bearer()` | 认证四件套 |
| Hono `cors` | 预检 + 回显 |

### 这一支的坑

- **同步驱动没有 await**。我第一版写了 `await db.select()...`，TS 不报错，运行时也"能跑"，但它根本不是 Promise，纯属自己骗自己。
- **`schema.ts` 只是模具，真正建表的是 `drizzle/` 里的 SQL**。`migrate()` 不跑，表就是不存在的。
- **`app.on("/api/auth/*")` 必须在鉴权中间件之前**，否则"要登录才能登录"。
- **这一支没有 `characters` 表**，`get_character` 还查不到库；三张资料表要等 `loopAgent` 才补。
- **`running` 锁在内存里**：多进程部署就形同虚设。

> 一句话记住：`schema.ts` 是图纸，`drizzle/` 是施工记录，`migrate()` 是开工。

---

## 3. `loopAgent`（`e458a90`）—— 给循环装刹车，让工具结果进历史

### 这一支解决了什么

三个问题一起解决：

1. `while(true)` 没刹车 → `maxSteps = 5`
2. 工具查完的结果没落库 → `onMessage` 回调
3. `runTurn` 挤在 `server.ts` 里 → 拆成 `chats/turn.ts`

顺便把资料表补齐，工具从一个变四个。

### 目录结构

```
src/
├── agents/（chat / tool-agent / tool-agentOpenSDK）
├── auth/auth.ts
├── chats/
│   ├── store.ts             ← 多了 nextSeq
│   └── turn.ts              ← 新增：runTurn 独立出来
├── db/
│   ├── index.ts
│   ├── schema.ts            ← 多了 5 张表
│   └── seed.ts              ← 新增：喂初始数据
├── env.ts
├── http/server.ts           ← 瘦身：turn 逻辑搬走了
├── memory/full-history.ts
├── models/deepseek.ts
├── prompts/system.ts
├── tools/
│   ├── get-character.ts
│   ├── get-weapon.ts        ← 新增
│   ├── get-artifact.ts      ← 新增
│   ├── get-yatta.ts         ← 新增（查外部接口）
│   ├── yatta.ts             ← 新增：fetchYattaItems
│   ├── index.ts
│   └── indexOpenSDK.ts
├── types.ts
├── utils/logger.ts
└── index.ts
```

### 方法声明

| 文件 | 声明 | 干什么 |
|---|---|---|
| `agents/tool-agent.ts` | `const maxSteps = 5` | 刹车 |
| | `reply(histories, onDelta?, onMessage?)` | 循环体里多了步数判断 |
| `chats/turn.ts` | `runTurn(userId, chatId, text, send)` | 校验 → append(user) → load → reply → done/error → finally 解锁 |
| `chats/store.ts` | `nextSeq(chat)` | 查这张会话已有多少条，+1 当事件序号 |
| `db/schema.ts` | `characters` | `name` 主键，rank / element / weaponType |
| | `weapons` | `name` 主键，rank / type |
| | `artifacts` | `name` 主键，effects |
| | `weaponRecommendations` | 角色-武器 多对多，`unique(characterName, weaponName)` |
| | `artifactRecommendations` | 角色-圣遗物 多对多，`unique(characterName, setName)` |
| `db/seed.ts` | `seed(db: DB)` | 全部用 `onConflictDoNothing()`，重启不会重复插 |
| `tools/yatta.ts` | `fetchYattaItems(kind: "avatar" \| "weapon" \| "reliquary")` | 拉外部数据，**没有缓存**；`get_yatta` 里按 avatar → weapon → reliquary 最多连发三次 |
| `tools/get-yatta.ts` | `definition` / `run({name})` | 查外部接口 |
| `tools/get-weapon.ts` | `definition` / `run({name})` | 查 `weapon_recommendations` |
| `tools/get-artifact.ts` | `definition` / `run({name})` | 查 `artifact_recommendations` |
| `tools/index.ts` | `allTools = [getCharacter, getWeapon, getArtifact, getYatta]` | 注册表变四个 |
| `http/server.ts` | 路由不变 | 但 `messageTurn` 里只剩"上锁 + streamSSE + 调 runTurn" |

### 逻辑闭环

```
POST /chats/:id/messages
   → messageTurn：startChatTurn 上锁
   → streamSSE：event "chat" → runTurn(userId, id, text, send)
         │
         ├─ append(user)                 ← 先落库，再读
         ├─ load(histories)              ← 全量读出来
         ├─ reply(histories, onDelta, onMessage)
         │     messages = [system, ...histories]
         │     ┌──────────── while(true) ─────────────────┐
         │     │ steps += 1                              │
         │     │ steps > 5 → return "查了几次还没写完…"   │
         │     │ callModel(messages, tools, onDelta)     │
         │     │ push assistant + onMessage(assistant)   │
         │     │ finishReason === "length" → return      │
         │     │ 没有 tool_calls → return content        │
         │     │ for call of tool_calls:                 │
         │     │     try  runTool(name, args)            │
         │     │     catch → result = { error: ... }     │
         │     │     push {role:"tool",                  │
         │     │           tool_call_id: call.id}        │
         │     │     onMessage(toolMessage)              │
         │     └──────── 回到 while 顶部 ──────────────────┘
         ├─ send("done", {seq, text})
         └─ finally finishChatTurn
```

### 技术栈

这一支没加新依赖，只是把已有的用得更狠：`maxSteps` 是纯 JS，`onConflictDoNothing` 是 drizzle 的，`unique()` 是 `drizzle-orm/sqlite-core` 的。

### 这一支的坑

- **`tool_call_id` 必须和模型发出来的 `call.id` 对上**。对不上，模型会认为"这不是我要的结果"，然后重复调同一个工具，一直到 `maxSteps`。
- **`finishReason === "length"` 不能执行工具**。输出被截断时，`arguments` 是半截 JSON，`JSON.parse` 直接炸。
- **工具报错不能抛出循环**。要用 `try/catch` 包成一条 `role:"tool"` 的消息回去，让模型知道"这次失败了"，而不是让整个请求 500。
- **`assistant` 的 tool_calls 指令本身也要落库**。不然重新加载历史时，会出现"有 tool 结果但没有对应的调用指令"，模型直接懵。
- **`seed` 必须幂等**。我当时没写 `onConflictDoNothing`，第二次启动就主键冲突。

> 一句话记住：工具结果必须带着 `tool_call_id` 回去，这是唯一的"对暗号"。

---

## 4. `ContextAgent`（`36ea590`）—— 上下文压缩

### 这一支解决了什么

历史越聊越长，迟早撑爆上下文。做法是：**只压缩"这一次送给模型的"，库里原文一个字不动。**

### 目录结构

文件树和 `loopAgent` 完全一样，没有新增文件。改的是三个地方：

```
src/agents/tool-agent.ts   ← + keep + compress + onSummarize 参数
src/chats/turn.ts          ← + onSummarize 回调，推 "summarize" 事件
src/http/server.ts         ← streamSSE 外面包 try/catch
```

### 方法声明

| 文件 | 声明 | 干什么 |
|---|---|---|
| `agents/tool-agent.ts` | `const keep = 6` | 最近 6 条原文保留 |
| | `compress(histories, onSummarize?)`（内部） | 切 → 摘要 → 拼回 |
| | `reply(histories, onDelta?, onMessage?, onSummarize?)` | 第四个回调 |
| `chats/turn.ts` | `runTurn(userId, chatId, text, send)` | `onSummarize` → `send("summarize", {text})` |

### 逻辑闭环

```
reply(histories)
   │
   ├─ histories.length <= 6  →  原样返回（大多数轮次走这里）
   │
   ├─ cut = length - 6
   │
   ├─ while (cut > 0 && histories[cut].role === "tool") cut -= 1
   │     切口落在 tool 上就往前挪
   │     为什么：tool 消息必须紧跟它的 assistant(tool_calls)
   │     从中间切开，recent 第一句是孤零零的 tool → 模型直接报错
   │
   ├─ cut === 0 → 放弃压缩，原样返回
   │     为什么：说明要丢的全是 tool，压出来是空摘要，白花一次模型调用
   │
   ├─ older  = slice(0, cut)     ← 要收成摘要的
   ├─ recent = slice(cut)        ← 原封不动带着
   │
   ├─ onSummarize() → SSE "summarize"
   │
   ├─ callModel([
   │      { role:"system", content:"把下面的旧对话收成一段…不要编。" },
   │      { role:"user",   content: JSON.stringify(older) }
   │   ])
   │
   └─ return [
         { role:"user", content:"此前对话摘要: " + 摘要 },
         ...recent
      ]
```

### 技术栈

没加依赖。就是"把模型自己当摘要器用"。

### 这一支的坑

- **压缩只改这一次的 `messages`**。`chat_messages` 表里原文还在，前端翻历史仍然是完整的。这点我一开始想反了，以为要删库。
- **切口必须避开 `tool`**。这是整段代码里最容易被忽略、也最容易炸的一行。
- **`cut === 0` 要直接放弃**。不然白调一次模型。
- **按条数不是按 token**。`keep = 6` 是偷懒，真正该按 token 估算（Claude Code 那种到 40k 才压）。
- **摘要提示词里写了"不要编"**。摘要一旦编造，后面所有回答都建立在假事实上。

> 一句话记住：压缩是"改写这一次的输入"，不是"删掉数据库"。

---

## 5. 参照答案：`genshin-agent-master`

老师那一版，用来对答案的。结构上和我最终的 `ContextAgent` 几乎一样，差别在这几处。

### 目录结构

```
src/
├── agents/（chat.ts / tool-agent.ts）   ← 没有 OpenSDK 版，删了
├── auth/auth.ts
├── chats/（store.ts / turn.ts）
├── db/（index.ts / schema.ts / seed.ts）
├── http/server.ts
├── models/deepseek.ts
├── prompts/system.ts
├── tools/（get-character / get-weapon / get-artifact / get-yatta / yatta / index）
├── utils/logger.ts
├── client.ts                            ← 我没有：CLI 客户端
└── index.ts                             ← 只有一行 listen(3000)
```

### 方法声明（只列我没有的）

| 文件 | 声明 | 干什么 |
|---|---|---|
| `http/server.ts` | `listen(port = 3000)` | 用 **Bun.serve**，不是 `@hono/node-server` |
| | `isMessagePost(req)`（内部） | 判断是不是发消息的 POST |
| `client.ts` | `authCall(path, body)` | 注册/登录，从响应头 `set-auth-token` 取 token |
| | `parseSse(block)` | 手写 SSE 解析：按 `event:` / `data:` 切 |
| | `chats(token)` | 拉会话列表 |
| | `say(token, text, chatId?)` | 发消息 + 读流 + 逐字打印 |
| | `startThinking()` | 转圈动画，返回一个"停"的函数 |
| `agents/tool-agent.ts` | `yattaDone`（循环内局部变量） | 查完 yatta 就强制收尾 |

### 老师的 `yattaDone` 到底在干嘛

```
for (const call of message.tool_calls) {
   if (yattaDone) break;              ← 后面的工具不再执行
   ...
   if (call.function.name === "get_yatta") yattaDone = true;
}

if (!yattaDone) continue;             ← 没查 yatta，正常回到 while 顶部

steps += 1;
if (steps > maxSteps) return "查了几次还没写完…";
const final = await callModel(messages, undefined, onDelta);   ← 注意：不传 tools
messages.push(final.message);
onMessage?.(final.message);
return final.message.content ?? "";
```

翻译成大白话：**yatta 是最后一块拼图。查完它，就别再给它工具了，直接逼它开口说人话。** 不传 `tools`，模型没有"再调一次"的选项，只能输出文本。

### 我和他的实质差异

| 点 | 我 | 老师 |
|---|---|---|
| 起服务 | `@hono/node-server` 的 `serve` | `Bun.serve` + `server.timeout(req, 0)` |
| SSE 超时 | 没处理 | 手动关掉 Bun 默认的 10 秒超时 |
| yatta 收尾 | 没写 | `yattaDone` + 不传 tools 强制收尾 |
| CLI 客户端 | 没写 | `client.ts`，手写 SSE 解析 + 打字机 |
| `seed` 签名 | `seed(db)` | `seed()`，直接闭包用全局 `db` |

**SSE 超时那条值得单独记**：Bun 默认 10 秒没有字节就掐连接。查工具的那几秒是没有 token 的，连接是静的。客户端被掐断后会重发同一个 POST，服务端就**新建第二个聊天、整轮再跑一遍**。`server.timeout(req, 0)` 就是"这条连接别计时"。

> 一句话记住：SSE 长连接最怕"安静"，查工具的那几秒必须主动关掉超时。

---

## 6. `node-ipc-demo` —— MCP 之前的预热

不是分支，是练习。但它是理解 MCP stdio 的最小模型。

### 目录结构

```
node-ipc-demo/
├── client.js            ← 父进程
└── src/
    ├── server.js        ← 子进程
    └── log.txt          ← 子进程写的日志（不能往 stdout 写）
```

### 方法声明

| 文件 | 声明 | 干什么 |
|---|---|---|
| `client.js` | 无导出，顶层执行 | `spawn(process.execPath, [server.js])`，`stdio: ["pipe","pipe","ignore"]` |
| | `readline.createInterface({ input: child.stdout })` | 读子进程回信 |
| `src/server.js` | `log(text)` | 往 `log.txt` 追加，**不碰 stdout** |
| | `serve()` | `readline` 读 `process.stdin`，一行一条请求 |

### 逻辑闭环

```
父进程 spawn 子进程
   │  stdio: [pipe, pipe, ignore]
   ├─ child.stdin.write(JSON.stringify({text:"hello child"}) + "\n")
   │
   ▼  子进程
   ├─ reader.on("line", line => {
   │      log("in  " + line)
   │      process.stdout.write(JSON.stringify({text:"hello father"}) + "\n")
   │   })
   │
   ▼  父进程
   └─ lines.on("line", line => console.log(line))
```

### 技术栈

`node:child_process` 的 `spawn`、`node:readline`、操作系统管道。没有网络、没有端口。

### 坑

- **stdout 是协议通道，日志必须走文件**。往 stdout 打一行 `console.log("调试")`，父进程就会把它当成一条消息解析，直接崩。
- **一行一条 JSON**。换行就是消息边界，这是 MCP stdio 的传输格式。
- **`server.js` 里那个换行是叠的**：`const response = JSON.stringify(...) + "\n"`，后面又 `process.stdout.write(response + "\n")`，等于一条消息后面跟了两个 `\n`，父进程 `readline` 会多收到一个空行。能跑，但边界不干净——正式协议里一条消息只带一个换行。
- **`stdio: [..., "ignore"]`**：子进程的 stderr 被丢掉，调试期想看报错就得改成 `"inherit"`。

> 一句话记住：MCP 的 stdio 就是"父进程 spawn 一个子进程，用一行一条 JSON 说话"。

---

# 第二部分 十节课

每节课同一个骨架：**卡在哪 → 想通了什么 → 代码长什么样 → 坑 → 一句话记住**。

---

## 第一课 模型是无状态的

### 我当时卡在哪

"我明明上一句说了我叫什么，它下一句就不认识了。是我参数传错了？"

### 想通了什么

模型那边**什么都不存**。它每次只看到我这一次请求里发过去的那个数组。所谓"记忆"，是我在每次请求里把历史重新打包塞进去。

### 代码长什么样

```ts
const messages: Message[] = [
  { role: "system", content: SYSTEM_PROMPT },
  ...histories,              // 历史是我自己塞的
  { role: "user", content: question },
];
```

### 坑

`histories` 里如果已经含了本次问题，就别再拼一次 `question`，不然同一句问两遍，模型会答得莫名其妙。

### 一句话记住

**记忆不是模型的属性，是我每次请求带过去的行李。**

---

## 第二课 记忆先放内存，再放磁盘

### 我当时卡在哪

"存哪？我以为要设计表、设计字段、写一堆 SQL。"

### 想通了什么

第一版根本不用数据库。一个数组就够：

```ts
const history: Message[] = [];
export const memory = {
  load: () => history,
  save: (msg: Message) => { history.push(msg); },
};
```

先让闭环跑起来，再谈持久化。**过早设计表结构，会卡在"字段该叫什么"上三天。**

### 坑

数组是引用。`load()` 返回的是同一个数组，调用方如果直接 `push`，等于绕过 `save`。要么返回副本，要么约定只能 `save`。

### 一句话记住

**先内存跑通，再换磁盘；先闭环，再工程。**

---

## 第三课 工具循环必须自己写

### 我当时卡在哪

"SDK 不是有 `runTools` 吗？我为什么要自己写 `while`？"

### 想通了什么

`runTools` 是黑盒：它把循环全做完了，但只在最后给你 `finalMessage()`。中间一个字都拿不到，做不了打字机，也没法在中途落库、加刹车。

手写循环其实只有四步：

```
调模型 → 有没有 tool_calls？
   没有 → 就是最终答案，return
   有   → 逐个执行 → 包成 role:"tool" → 塞回去 → 再调
```

### 代码长什么样

```ts
while (true) {
  steps += 1;
  if (steps > maxSteps) return "查了几次还没写完，换个问法再试一次";

  const { message, finishReason } = await callModel(messages, tools, onDelta);
  messages.push(message);
  onMessage?.(message);

  if (finishReason === "length") return message.content ?? "";
  if (!message.tool_calls?.length) return message.content ?? "";

  for (const call of message.tool_calls) {
    const result = await runTool(call.function.name, JSON.parse(call.function.arguments));
    messages.push({ role: "tool", tool_call_id: call.id, content: JSON.stringify(result) });
  }
}
```

### 坑

- 没有 `maxSteps`，模型犯傻就无限转。
- `tool_call_id` 不配对，模型会重复调同一个工具。

### 一句话记住

**工具循环只有四步：调、判、执行、回灌。**

---

## 第四课 流式是两条通道

### 我当时卡在哪

"收回来的东西乱七八糟，一会儿有文字一会儿没有，`content` 还老是 `null`。"

### 想通了什么

一个 chunk 里，`delta.content` 和 `delta.tool_calls` **互斥**。模型这一轮要么在吐字，要么在下指令，不会同时干两件。

所以我要两个累加器：

- `currentFullContent`：文本通道，`+=` 就完事
- `currentFullToolsCall[index]`：工具通道，按 `index` 分桶，再拼 `id` / `name` / `arguments`

### 代码长什么样

```ts
for await (const chunk of stream) {
  const delta = chunk.choices[0]?.delta;
  if (!delta) continue;

  if (delta.content) {
    currentFullContent += delta.content;
    onDelta?.(delta.content);          // 只有文本才推给前端
  }

  for (const tc of delta.tool_calls ?? []) {
    const cur = currentFullToolsCall[tc.index];
    if (cur) {
      if (tc.id) cur.id += tc.id;
      if (tc.function?.name) cur.name += tc.function.name;
      if (tc.function?.arguments) cur.args += tc.function.arguments;
    } else {
      currentFullToolsCall[tc.index] = {
        id: tc.id ?? "", name: tc.function?.name ?? "", args: tc.function?.arguments ?? "",
      };
    }
  }
}
```

### 坑一：`id` 用 `+=` 有雷

正常情况 `id` 只在第一片出现，`+=` 和 `=` 结果一样，所以能跑。但服务端如果重复下发同一个 `id`，就会拼成 `call_01call_01`，模型认不出。安全写法是**第一片赋值，后面覆盖不追加**。

### 坑二：`onDelta` 该不该 `await`

我现在写的是 `void send(...)` —— 发射后不管，为了不阻塞下一个 token。代价是：如果客户端断线，`send` 的 rejection 没人接。老师的写法是 `await`，顺序有保证，但会拖慢吞吐。**这是取舍，不是对错。**

### 一句话记住

**文本和工具是两条互斥的通道，各配一个累加器。**

---

## 第五课 SSE 不是"一次性返回"

### 我当时卡在哪

"`c.json()` 一行就返回了，怎么让它一点一点吐？"

### 想通了什么

SSE 是一个**不结束的响应**。`streamSSE` 的回调里，`stream.writeSSE` 每调一次，就往客户端推一条。回调不 return，连接就不关。

事件类型我用了这几个：

| event | 什么时候 | data |
|---|---|---|
| `chat`（早期叫 `session`） | 一开始 | `{chatId}` |
| `token` | 每个 delta | `{seq, text}` |
| `summarize` | 触发压缩 | `{text}` |
| `done` | 整轮结束 | `{seq, text}` |
| `error` | 中途炸了 | `{message}` |

### 代码长什么样

```ts
return streamSSE(c, async (stream) => {
  try {
    await stream.writeSSE({ event: "chat", data: JSON.stringify({ chatId: id }) });
    await runTurn(userId, id, text, async (event, data) => {
      await stream.writeSSE({ event, data: JSON.stringify(data) });
    });
  } catch (err) {
    await stream.writeSSE({ event: "error", data: JSON.stringify({ message: "..." }) });
  }
});
```

### 坑

- **不能在 `streamSSE` 外面再 `return c.json(...)`**。一个请求只能有一个响应。
- **必须 `try/catch` 包住**。回调里抛异常，连接会直接断，客户端只看到"网络错误"，什么信息都没有。
- **`seq` 是为了排序**。前端拿到的 token 顺序不一定可靠，带个序号能自己拼。

### 一句话记住

**SSE 是"不 return 的响应"，写一次推一条，不写就静默。**

---

## 第六课 CORS 与鉴权的顺序

### 我当时卡在哪

"终端里 `curl` 能通，浏览器就是 401 / CORS error，到底谁拦的？"

### 想通了什么

浏览器有两道关，顺序是固定的：

```
1. 预检 OPTIONS  →  服务端必须回 Access-Control-Allow-*
2. 真实请求      →  才轮到我自己的鉴权中间件
```

如果预检没过，真实请求根本发不出去，我在服务端打的日志一条都不会有。

### CORS 预检七步

```
浏览器发现这是跨域 + 带 Authorization（非简单请求）
  ① 先发 OPTIONS，带 Origin / Access-Control-Request-Method / -Headers
  ② 服务端 cors 中间件回：
       Access-Control-Allow-Origin: <回显 Origin>
       Access-Control-Allow-Methods: GET,POST,...
       Access-Control-Allow-Headers: Content-Type, Authorization
       Access-Control-Allow-Credentials: true
  ③ 浏览器比对：Origin 对得上？方法允许？头允许？
  ④ 全过 → 才发真实 POST
  ⑤ 真实响应回来，浏览器再检查一遍 Allow-Origin
  ⑥ 带 Cookie 时 Allow-Origin 不能是 `*`，必须回显具体源
  ⑦ 自定义响应头（比如 `set-auth-token`）要额外 Expose，否则 JS 读不到
```

### 坑

- **`origin: "*"` + `credentials: true` 是非法的组合**。必须 `origin: (o) => o` 回显。
- **`allowHeaders` 漏了 `Authorization`**，预检就过不去，浏览器只报 CORS error，不告诉你缺哪个头。
- **鉴权中间件必须排在 `/api/auth/*` 之后**。登录注册不能要求先登录。

### 一句话记住

**CORS 拦的不是"发请求"，拦的是"读响应"；预检是浏览器替我发的一次试探。**

---

## 第七课 SQLite + Drizzle 两阶段

### 我当时卡在哪

"`drizzle/` 这个文件夹我完全看不懂：SQL、快照、`_journal.json`，三个东西各是啥？"

### 想通了什么

两阶段，别混：

```
开发期（我手动跑）
  改 schema.ts ──npm run db:generate──▶ ① SQL 文件
                                        ② 快照（上次的表结构）
                                        ③ _journal.json（更新日志）

运行期（程序自己跑）
  migrate(db, { migrationsFolder: "./drizzle" })
     → 读 journal，看数据库到哪一版
     → 把没跑过的 SQL 按顺序执行
```

`schema.ts` 是**图纸**，`drizzle/` 是**施工记录**，`migrate()` 是**开工**。少任何一个，表都不存在。

### 我这三次迁移各干了什么

```
drizzle/
├── 0000_simple_nextwave.sql       ← SqlitAgent：better-auth 四表 + chats + chat_messages
├── 0001_bouncy_james_howlett.sql  ← loopAgent：characters / weapons / artifacts
│                                    + 两张推荐表 + 两个唯一索引
├── 0002_confused_gargoyle.sql     ← 只干了一件事：把两个唯一索引改名
│                                    DROP artifact_recommendations_character_name_set_name_unique
│                                    CREATE uniq_artifact_rec
└── meta/                          ← 三个快照 + _journal.json（版本台账）
```

0002 是我当时最懵的一条：我没加表没加字段，只是把 `unique()` 起了个名字 `uniq_weapon_rec`，drizzle 就判定"索引变了"，生成了一对 `DROP INDEX` + `CREATE INDEX`。

**记住这个脾气：drizzle 比对的是快照，不是你的意图。** 你改了名字它当改结构，你不 generate 它就当你没改。

### 代码长什么样

```ts
const sqlite = new Database("agent.sqlite");
sqlite.pragma("journal_mode = WAL");     // 读写并发，代价是多 -wal / -shm 两个文件
sqlite.pragma("foreign_keys = ON");      // 外键约束
export const db = drizzle(sqlite, { schema });
migrate(db, { migrationsFolder: "./drizzle" });
seed(db);
export default db;
```

### 坑

- **同步驱动没有 await**。`better-sqlite3` 是同步的，`.all()` 直接返回结果。
- **整条 Message 存成 JSON 字符串**。`chat_messages.body` 就是一个 `text`，不做字段拆解。好处是加字段不用改表，坏处是不能按内容查。
- **`seed` 必须幂等**，`onConflictDoNothing()` 不是可选，是必需。
- **`import "./env"` 必须在最前面**。`deepseek.ts` 在模块顶层 `new OpenAI({ apiKey: process.env.xxx })`，顺序错了就是空字符串。

### 一句话记住

**generate 是画图，migrate 是施工；图纸改了不施工，表永远不存在。**

---

## 第八课 刹车、落库、幂等

### 我当时卡在哪

"如果模型犯傻一直调工具，我这服务不就挂那了？"

### 想通了什么

三道保险，各管一件事：

| 保险 | 防什么 |
|---|---|
| `maxSteps = 5` | 无限循环 |
| `finishReason === "length"` 就停 | 半截 JSON 去执行工具 |
| `onMessage` 每条都落库 | 历史缺一段，下一轮模型懵 |

### 老师的 `yattaDone`

```ts
let yattaDone = false;
for (const call of message.tool_calls) {
  if (yattaDone) break;
  ...
  if (call.function.name === "get_yatta") yattaDone = true;
}
if (!yattaDone) continue;

const final = await callModel(messages, undefined, onDelta);   // 不给 tools
return final.message.content ?? "";
```

意思：**查完最后一块拼图，就别再给它工具了，逼它开口。** 不给 `tools`，它没有"再调一次"的选项。

### 坑

- 工具报错要 `try/catch` 包成 `role:"tool"` 回去，不能让异常穿出循环。
- `assistant` 的 tool_calls 指令本身也要落库，不然重新加载时"有结果没指令"。
- 并发锁 `running` 在内存里，多进程就失效。

### 一句话记住

**刹车防死循环，length 防半截参数，onMessage 防历史缺页。**

---

## 第九课 上下文压缩

### 我当时卡在哪

"我最朴素的想法是删掉旧消息，可删了之后模型就忘了前面说过什么。"

### 想通了什么

**不是删，是改写这一次的输入。** 旧对话收成一段摘要，原文还在库里。

### 代码长什么样

```ts
if (histories.length <= keep) return histories;

let cut = histories.length - keep;
while (cut > 0 && histories[cut].role === "tool") cut -= 1;
if (cut === 0) return histories;

const older = histories.slice(0, cut);
const recent = histories.slice(cut);

await onSummarize?.();
const { message } = await callModel([
  { role: "system", content: "把下面的旧对话收成一段。留下角色名、已经查到的资料、用户还没问完的问题。不要编。" },
  { role: "user", content: JSON.stringify(older) },
]);

return [{ role: "user", content: "此前对话摘要: " + (message.content ?? "") }, ...recent];
```

### 两个切口为什么要这么写

**`while (cut > 0 && histories[cut].role === "tool") cut -= 1`**

`tool` 消息必须紧跟它的 `assistant(tool_calls)`。切口落在 `tool` 上，`recent` 第一句就是孤零零的 tool 结果，模型直接报错。所以往前挪，把那条 assistant 也留在原文里。

**`if (cut === 0) return histories`**

挪到 0 说明要丢的全是 tool 消息，压出来是空摘要，白花一次模型调用。

### 坑

- 按条数不是按 token，`keep = 6` 是偷懒。
- 摘要提示词必须写"不要编"，一旦编造，后面全建立在假事实上。
- `onSummarize` 要推给前端，否则用户会看到"回答突然变短"但不知道为什么。

### 一句话记住

**压缩改的是这一次的输入，不是数据库；切口不能落在 tool 上。**

---

## 第十课 MCP 其实就是 stdio

### 我当时卡在哪

"MCP 听起来像个协议，是不是要写一堆网络代码？"

### 想通了什么

本地 MCP 的传输就是**父进程 spawn 一个子进程，用一行一条 JSON 说话**。跟 `node-ipc-demo` 一模一样。

```
父进程（IDE / 客户端）
   │  spawn
   ├── stdin  ──▶ 子进程
   ├── stdout ◀── 子进程
   └── stderr（日志，不参与协议）
```

### 代码长什么样

```js
const child = spawn(process.execPath, [serverPath], {
  stdio: ["pipe", "pipe", "ignore"],
});
child.stdin.write(JSON.stringify({ text: "hello child" }) + "\n");

const lines = readline.createInterface({ input: child.stdout, crlfDelay: Infinity });
lines.on("line", (line) => console.log(line));
```

### 坑

- **stdout 只能放协议**。`console.log("调试")` 会变成一条非法消息，父进程直接崩。日志写文件。
- **一行一条 JSON**，换行就是边界。
- `crlfDelay: Infinity` 是为了兼容 Windows 的 `\r\n`。

### 一句话记住

**MCP 本地传输 = spawn + stdio + 一行一条 JSON。**

---

# 第三部分 附录

## 附一 框架速查

| 框架 | 一句话 | 我踩过的点 |
|---|---|---|
| Hono | 基于 Web 标准的轻量路由，`c` 同时管请求和响应 | handler 必须 `return` 响应，不像 Express 靠 `res.send()` 副作用 |
| `hono/streaming` | `streamSSE(c, cb)`，cb 不结束连接就不关 | 不能在外面再 `return c.json()` |
| `hono/cors` | 预检 + 回显 | `origin:"*"` 和 `credentials:true` 不能共存 |
| `@hono/node-server` | 把 Hono 挂到 Node 的 `http` 上 | 我用的；老师用 `Bun.serve` |
| Drizzle | 用 TS 写表结构，翻译成 SQL | `schema.ts` 不等于建表，要 `migrate()` |
| drizzle-kit | `db:generate` 出 SQL + 快照 + journal | 快照是给下一次 diff 用的，别手改 |
| better-sqlite3 | 同步 SQLite 驱动 | 没有 `await`，别写 `await db.select()` |
| better-auth | 认证全家桶 | `/api/auth/*` 必须排在鉴权中间件之前 |
| `bearer()` 插件 | 允许 `Authorization: Bearer` | 响应头 `set-auth-token`，CORS 要 Expose 才读得到 |
| `openai` SDK | `baseURL` 指到 DeepSeek 就能用 | `runTools` 是黑盒，拿不到中间流 |
| `node:readline` | 按行读 | MCP / CLI / 子进程通信全靠它 |
| `node:child_process` | `spawn` 起子进程 | `stdio` 三个位置分别是 stdin/stdout/stderr |

## 附二 名词用我自己的话说

| 名词 | 我的说法 |
|---|---|
| chunk | 流里飘过来的一小片，一次 `for await` 拿一个 |
| delta | chunk 里的"增量"，只有新吐的那一点 |
| `finish_reason` | 这一轮为什么停：`stop` 正常、`length` 被截断、`tool_calls` 要调工具 |
| `tool_call_id` | 对暗号用的编号，工具结果必须带着它回去 |
| 幂等 | 跑一次和跑十次结果一样，`onConflictDoNothing` 就是干这个的 |
| 预检 | 浏览器先发个 `OPTIONS` 问"我能发吗" |
| 回显 | `Allow-Origin` 不能写 `*`，要把请求的 `Origin` 原样返回 |
| WAL | SQLite 的日志模式，读写能并发，代价是多两个文件 |
| 快照 | drizzle 记的"上一次表结构长什么样"，用来算下一次 diff |
| fire-and-forget | `void promise`，发射后不管，不阻塞当前流程 |
| 洋葱模型 | 中间件：进门前做一遍，放行，出门后再做一遍 |

## 附三 还欠的账

这些不是"比老师少什么"，是**我下一步要自己动手补的**：

1. `thinking` 字段的类型声明补上，把 `typecheck` 跑绿。
2. `yattaDone` 强制收尾逻辑补进我的版本。
3. 压缩从"按条数"升级成"按 token 估算"。
4. 多实例部署时，把 `running` 锁从 `Map` 换成 Redis 或数据库。
5. 补 `sampling` 手稿里的温度 / 思考档位实验。
6. 把老师的 `client.ts` 抄一遍，练手写 SSE 解析。
7. MCP 那部分只做了 stdio 预热，JSON-RPC 2.0 的完整协议还没实现。
8. SSE 超时：`@hono/node-server` 下怎么关掉"静默超时"，还没验证。

## 最后九句话

1. 模型是无状态的，记忆是我每次带过去的行李。
2. 先内存跑通，再换磁盘；先闭环，再工程。
3. 工具循环只有四步：调、判、执行、回灌。
4. 文本和工具是两条互斥的通道，各配一个累加器。
5. SSE 是"不 return 的响应"。
6. CORS 拦的是读响应，预检是浏览器替我发的一次试探。
7. generate 是画图，migrate 是施工。
8. 刹车防死循环，length 防半截参数，onMessage 防历史缺页。
9. 压缩改的是这一次的输入，不是数据库。

第十句留给我自己：**每一支只解决一个问题，别想着一次写完。**