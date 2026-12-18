```reStructuredText
[前端]
  │ POST /messages (token, {"text": "胡桃是什么元素？"})
  ▼
server.ts -> messageTurn()
  │ 调 startSessionTurn() -> 上锁 running = true
  │ 建立 streamSSE
  │ 调 runTurn(...)
  ▼
turn.ts -> runTurn()
  │ 调 append() -> 存用户问题
  │ 调 load() -> 拿历史记录
  │ 调 reply(histories, onDelta)
  ▼
tool-agent.ts -> reply()
  │ 组装 system + histories
  │ 进入 while(true)
  │ 调 callModel()
  ▼
deepseek.ts -> callModel()
  │ 发起大模型网络请求
  │ 大模型返回 toolCalls: [{name: "get_character", args: "{\"name\":\"胡桃\"}"}]
  │ 返回 {content: "", toolCalls} 给 tool-agent.ts
  ▼
tool-agent.ts -> reply() (继续 while 循环内)
  │ 解析 toolCalls，找到 tools/index.ts 里的 get_character.ts
  │ 执行 implementation() -> 返回 {element: "火"}
  │ 把 {element: "火"} 塞进 messages (role: "tool")
  │ 再次调 callModel()
  ▼
deepseek.ts -> callModel() (第二次请求)
  │ 大模型看到工具结果，生成文本："胡桃是火元素角色。"
  │ onDelta("胡桃") -> 抛回 turn.ts -> 传给前端 (SSE token)
  │ onDelta("是火") -> 抛回 turn.ts -> 传给前端 (SSE token)
  │ 返回最终 {content: "胡桃是火元素角色。", toolCalls: []}
  ▼
tool-agent.ts -> reply()
  │ 没有 toolCalls 了，return content
  ▼
turn.ts -> runTurn()
  │ 调 append() -> 存 AI 最终回答
  │ 调 send("done") -> 告诉前端结束
  │ 执行 finally { running = false } -> 解锁
  ▼
[前端] 收到 done 事件，关闭连接，渲染完毕。
```

样例

- 第一轮 `callModel`：大模型决定调用工具

```typescript
// 【包 1】建立连接，声明本次发言的角色是 assistant，正文 content 为空字符串
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}

// 【包 2】开始下发第 0 号工具调用的“元数据”（调用 ID 和函数名），此时参数 arguments 还是空的
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"call_00_In2YUdSs1EuVlMrAFJKu1765","type":"function","function":{"name":"get_character","arguments":""}}]},"finish_reason":null}]}

// 【包 3】开始一个 Token 一个 Token 地流式吐出参数 JSON 字符串（第 1 片）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\""}}]},"finish_reason":null}]}

// 【包 4】继续吐出参数碎片（第 2 片）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"name"}}]},"finish_reason":null}]}

// 【包 5】继续吐出参数碎片（第 3 片）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\":\""}}]},"finish_reason":null}]}

// 【包 6】继续吐出参数碎片（第 4 片）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"孙悟空"}}]},"finish_reason":null}]}

// 【包 7】继续吐出参数碎片（第 5 片，JSON 右括号闭合）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"}"}}]},"finish_reason":null}]}

// 【包 8】本轮流式输出结束！注意 finish_reason 是 "tool_calls"（代表暂停对话，等后端运行工具）
data: {"id":"chatcmpl-01","choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}

// 【流结束标志】OpenAI/DeepSeek 协议固定的流终止符
data: [DONE]
```

```json
{
  "content": "",
  "toolCalls": [
    {
      "id": "call_00_In2YUdSs1EuVlMrAFJKu1765",
      "name": "get_character",
      "args": "{\"name\":\"孙悟空\"}"
    }
  ]
}
```



- 第二轮 `callModel`：大模型拿到工具结果后，向用户流式输出回答

```typescript
// 【包 1】建立连接，声明本次发言的角色是 assistant，正文 content 初始为空
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}

// 【包 2】开始吐出第 1 个词（走 content 轨道！）
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"你好"},"finish_reason":null}]}

// 【包 3】吐出第 2 个词
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"！孙悟空"},"finish_reason":null}]}

// 【包 4】吐出第 3 个词
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"的称号是"},"finish_reason":null}]}

// 【包 5】吐出第 4 个词
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"“齐天大圣”"},"finish_reason":null}]}

// 【包 6】吐出第 5 个词
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"，使用的武器是"},"finish_reason":null}]}

// 【包 7】吐出第 6 个词
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{"content":"如意金箍棒。"},"finish_reason":null}]}

// 【包 8】本轮流式输出结束！注意 finish_reason 变成了 "stop"（代表整句话自然说完了）
data: {"id":"chatcmpl-02","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

// 【流结束标志】
data: [DONE]
```

```json
{
  "content": "你好！孙悟空的称号是“齐天大圣”，使用的武器是如意金箍棒。",
  "toolCalls": []
}
```

tools be like

```typescript
// 严格遵守 types.ts 里 ToolDefinition 的模具来创建一个“查天气工具”
const weatherTool: ToolDefinition = {
  type: "function",
  function: {
    // 1. 给大模型看的说明书（发给 DeepSeek / OpenAI）
    name: "getWeather",
    description: "当用户询问某个城市的天气时，调用此工具获取实时气温",
    parameters: {
      type: "object",
      properties: {
        city: { type: "string", description: "城市名称，例如：北京" }
      },
      required: ["city"]
    },
    
    // 2. 给本地服务器自己跑的真实代码（对应 tool-agent.ts 第 30 行的 implementation）
    implementation: async (args: { city: string }) => {
      // 这里可以去调真实的天气接口，这里简单模拟返回
      return { city: args.city, temperature: "25°C", weather: "晴" };
    }
  }
};
```



```
PS D:\JOBt\MCP\agentCS> git status
PS D:\JOBt\MCP\agentCS> git branch
PS D:\JOBt\MCP\agentCS> git add .
PS D:\JOBt\MCP\agentCS> git commit -m "CS架构"           
PS D:\JOBt\MCP\agentCS> git push
PS D:\JOBt\MCP\agentCS> git branch SqlitAgent
PS D:\JOBt\MCP\agentCS> git status
PS D:\JOBt\MCP\agentCS> git branch 
PS D:\JOBt\MCP\agentCS> git switch SqlitAgent
PS D:\JOBt\MCP\agentCS> git branch
PS D:\JOBt\MCP\agentCS> git switch master    
PS D:\JOBt\MCP\agentCS> git switch SqlitAgent
```



```
前端在 http://localhost:5173 发一条消息：
前端 fetch("http://localhost:3000/messages", {
  method: "POST",
  headers: { "Content-Type": "application/json" },  // ← 触发预检
  credentials: "include",                            // ← 带 Cookie
  body: JSON.stringify({ text: "你好" }),
})
1. 浏览器发现：跨域 + application/json + 带凭证 → 需要预检

2. 先发 OPTIONS 预检请求
   浏览器 ──OPTIONS /messages──▶ 后端 :3000
     Origin: http://localhost:5173
     Access-Control-Request-Method: POST
     Access-Control-Request-Headers: content-type

3. 后端 CORS 中间件处理 OPTIONS，回响应头（无 body）
   浏览器 ◀── 后端
     Access-Control-Allow-Origin: http://localhost:5173   ← 函数返回的 origin
     Access-Control-Allow-Credentials: true
     Access-Control-Allow-Methods: GET,POST,PUT,DELETE,OPTIONS
     Access-Control-Allow-Headers: Content-Type,Authorization

4. 浏览器检查：Origin 匹配、方法在允许列表、头在允许列表、凭证也允许 → 预检通过 ✅

5. 发真实请求
   浏览器 ──POST /messages + Cookie + JSON──▶ 后端 :3000

6. 后端业务处理（鉴权 → messageTurn → SSE 流式推回复）
   浏览器 ◀── 响应（同样带 CORS 头 + SSE 数据流）── 后端

7. 浏览器检查响应头，通过 → 把数据交给前端 JS ✅
```



```
你写/改 schema.ts ──npm run db:generate──▶ 生成 ①SQL文件 ②快照 ③更新日志
                                              │
                  npm run db:push 或启动时 migrate() ──▶ 应用到 agent.sqlite
```



```
1. drizzle.config.ts — 配置
import { defineConfig } from "drizzle-kit";

export default defineConfig({
  dialect: "sqlite",                    // 数据库类型是 SQLite
  schema: "./src/db/schema.ts",         // 表定义文件在哪
  out: "./drizzle",                     // 生成的迁移文件输出到哪
  dbCredentials: { url: "./agent.sqlite" },  // 数据库文件位置（db:push 时用）
});

2. src/db/schema.ts — 表定义的源头

TS 声明了 6 张表：user、session、account、verification（这四张是 better-auth 要求的认证表）、chats、chatMessages（你自己的业务表）

export const chats = sqliteTable("chats", {
  id: text("id").primaryKey(),
  userId: text("user_id").notNull().references(() => user.id, { onDelete: "cascade" }),
  createdAt: integer("created_at", { mode: "timestamp_ms" }).notNull(),
});
最后 export const schema = { user, session, ... } 把所有表打包导出，供 db/index.ts 使用

3. drizzle/0000_simple_nextwave.sql — 生成的 SQL 脚本
npm run db:generate 根据 schema.ts 自动生成的：
0000：迁移序号（第 0 个，也就是初始建表）
simple_nextwave：随机生成的唯一名,避免重名
内容就是一堆 CREATE TABLE和 schema.ts对应,eg:
CREATE TABLE `chats` (
	`id` text PRIMARY KEY NOT NULL,
	`user_id` text NOT NULL,
	`created_at` integer NOT NULL,
	FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON UPDATE no action ON DELETE cascade
);
//是 drizzle 的分隔标记，告诉迁移工具"这里是一条独立 SQL 语句的边界"，执行时按这个切分逐条跑
--> statement-breakpoint
CREATE TABLE `chat_messages` (
	`id` integer PRIMARY KEY AUTOINCREMENT NOT NULL,
	`chat_id` text NOT NULL,
	`body` text NOT NULL,
	`created_at` integer NOT NULL,
	FOREIGN KEY (`chat_id`) REFERENCES `chats`(`id`) ON UPDATE no action ON DELETE cascade
);
//为什么不手写 SQL 而要生成？
//因为 schema.ts 是唯一真相源：
//改表结构只改 TS，generate 一下 SQL 自动更新，不会出现"代码和数据库对不上"
//而且下次改表时，drizzle 会对比快照，只生成 ALTER TABLE 增量语句，不会重建表丢数据

4. drizzle/meta/_journal.json — 迁移日志
{
  "version": "7",
  "dialect": "sqlite",
  "entries": [
    {
      "idx": 0,
      "version": "6",
      "when": 1795430400556,
      "tag": "0000_simple_nextwave",
      "breakpoints": true
    }
  ]
}
entries 数组按顺序记录所有迁移
目前只有一条：idx: 0，tag 对应那个 SQL 文件名 0000_simple_nextwave
breakpoints: true 表示这个迁移文件里有 statement-breakpoint 分隔符
migrate() 启动时就是读这个 journal,按 idx 顺序逐个执行还没跑过的迁移
将来你再加表,会出现 0001_xxx.sql 和对应的 entry，自动排在后面

5. drizzle/meta/0000_snapshot.json — 表结构快照
这个文件很大 400 多行,是 schema.ts 当前表结构的一份 JSON 格式快照
它记录了每张表的每一列 类型、是否主键、是否非空、默认值、索引、外键等全部信息,比如 chats 表：
"chats": {
  "name": "chats",
  "columns": {
    "id": { "name": "id", "type": "text", "primaryKey": true, ... },
    "user_id": { ... },
    "created_at": { ... }
  },
  "foreignKeys": {
    "chats_user_id_user_id_fk": {
      "tableFrom": "chats", "tableTo": "user",
      "columnsFrom": ["user_id"], "columnsTo": ["id"],
      "onDelete": "cascade"
    }
  }
}
它的作用：下次你跑 db:generate 时，drizzle 会拿当前 schema.ts 和这个快照做 diff，算出"改了什么"，然后只生成增量的迁移 SQL
eg:加了一列就生成 ALTER TABLE ... ADD COLUMN,而不是每次都全部重建
所以这个文件不能删,删了 drizzle 就没法 diff，会当成全新数据库生成全套建表语句
prevId 字段（0000_snapshot.json:5）指向上一个快照的 id，"00000000-..." 表示这是第一个快照，前面没有了——形成一条快照链

6. 启动时 migrate() 怎么把这些串起来
migrate(db, { migrationsFolder: "./drizzle" });
应用启动时它会：
在 agent.sqlite 里查或建一张 __drizzle_migrations 表,记录已执行的迁移
读 meta/_journal.json,拿到所有迁移的顺序
对比"已执行"和"全部迁移"，找出没跑过的
按顺序执行那些 .sql 文件里的建表语句
跑完后在 __drizzle_migrations 里打标记
这样保证每次启动数据库结构都是最新的，而且重复启动不会重复建表（已执行的会跳过）

7. 几个 npm 脚本的区别
package.json 里：
npm run db:generate：根据 schema.ts 生成新的迁移 SQL + 更新快照 + 更新 journal 只生成文件，不动数据库 
npm run db:push：把 schema.ts 的变化直接推到数据库（不生成迁移文件，适合开发期快速调整）。
npm run db:studio：启动一个可视化界面查看/编辑数据库数据。
启动时的 migrate()：执行已生成的迁移文件到数据库。
日常开发流程：改了 schema.ts → 跑 db:generate 生成迁移 → 重启服务（migrate 自动应用）→ 搞定



schema.ts（你写的表定义）
    │ npm run db:generate
    ▼
drizzle/
  ├─ 0000_simple_nextwave.sql   ← 建表 SQL（给 migrate 执行）
  └─ meta/
      ├─ _journal.json          ← 迁移目录（顺序、清单）
      └─ 0000_snapshot.json     ← 结构快照（下次 generate 做 diff）
    │
    │ 启动时 db/index.ts:12 migrate()
    ▼
agent.sqlite（真实数据库文件）
    │
    ▼
db（drizzle 实例）← store.ts 用它查/写 chats、chat_messages
```





```
这 4 个路由不是"有先后顺序"的，而是各自独立的功能
GET 和 POST 是完全解耦的两个操作，前端想调哪个就调哪个，没有强制顺序
/chats GET 打开 App 首页时 拿聊天列表（左侧那栏会话列表）
/chats/:id/messages GET 点开某个聊天时 拿这个聊天的历史消息（刷新页面后要恢复记录）
/messages POST 用户发第一条消息时 新建一个聊天 + 存消息 + AI 回复
/chats/:id/messages POST 在已有聊天里发消息时 存消息 + AI 回复

场景 A：新用户第一次打开 App
1. 用户打开 App
   前端自动调 ──GET /chats──▶ 后端
   后端查数据库 → 这个用户一条聊天都没有
   返回 { chats: [] }   ← 空数组！

2. 前端拿到空数组，展示空状态（比如一个大大的"+ 开始新对话"按钮，或引导语）

3. 用户在输入框打字"你好"，点发送
   前端调 ──POST /messages { text: "你好" }──▶ 后端
   （注意：没有 chatId，因为是全新对话）
   
   后端 startChatTurn(userId, undefined) → 自动新建一个聊天（生成 UUID）
   存用户消息 → 调 AI → SSE 流式推回复
   第一条事件推 { event: "chat", data: { chatId: "abc123" } }
   前端从 SSE 里拿到 chatId，存起来

4. 回复完了
   前端刷新一下左侧列表（再调一次 GET /chats）→ 现在能看到刚建的这个聊天了
   
关键点：新用户第一次用，GET /chats 就是返回空数组 []，这完全正常、是预期行为。前端拿到 [] 就显示空状态，不会报错

场景 B：老用户打开 App，继续上次的聊天
1. 用户打开 App
   前端调 ──GET /chats──▶ 后端 → 返回 [{ id: "abc123", preview: "你好", ... }]
   前端渲染左侧聊天列表

2. 用户点击 "abc123" 这个聊天
   前端调 ──GET /chats/abc123/messages──▶ 后端
   后端 load(userId, "abc123") → 返回这个聊天的所有历史消息
   前端把历史消息渲染在右侧对话区（恢复上次的对话内容）

3. 用户继续输入"再问你一个问题"，点发送
   前端调 ──POST /chats/abc123/messages { text: "..." }──▶ 后端
   （注意：这次带了 chatId，因为是接着已有聊天说）
   
   后端 startChatTurn(userId, "abc123") → 校验归属 + 检查 busy → 存消息 → AI 回复
   
   
 打开 App
  └─ GET /chats → 渲染左侧列表（新用户就是 []）

点开某个聊天
  └─ GET /chats/:id/messages → 渲染右侧历史

发消息
  ├─ 新对话：POST /messages { text } → 后端建聊天 + 存 + AI 回复（SSE 推回 chatId）
  └─ 续聊：  POST /chats/:id/messages { text } → 后端存 + AI 回复

（POST 和 GET 之间没有先后依赖，GET 只管"恢复展示"，POST 只管"写入新消息"）
```





```
auth.handler 是 better-auth 提供的一个请求处理函数，你把原始 HTTP 请求扔给它，它内部自己路由分发（/api/auth/sign-up/email 走注册逻辑、/api/auth/sign-in/email 走登录逻辑、/api/auth/get-session 走查会话逻辑……），然后返回响应。你不用自己写这些接口的代码，better-auth 全包了server.ts：import { auth } from "../auth/auth";==>把 auth.ts 通过 export 引入auth对象

app.on(["GET", "POST"], "/api/auth/*", (c) => auth.handler(c.req.raw));==>auth.handler是
auth.ts中 betterAuth({...}) 返回的对象上的一个方法

auth.ts 里 betterAuth({...})  →  生成一个 auth 对象（含 handler、api 等方法）
        │ export
        ▼
server.ts import { auth }  →  拿到 auth 对象
        │ 用 auth.handler
        ▼
把 /api/auth/* 的请求交给 auth.handler 处理

auth.handler 是 better-auth 提供的一个请求处理函数，你把原始 HTTP 请求扔给它，它内部自己路由分发（/api/auth/sign-up/email 走注册逻辑、/api/auth/sign-in/email 走登录逻辑、/api/auth/get-session 走查会话逻辑……），然后返回响应。你不用自己写这些接口的代码，better-auth 全包了
```







```
better-auth 是一个完整的认证（Authentication，简称 Auth）解决方案，帮你解决"这个用户是谁、有没有登录、能不能访问"的问题

什么是"认证"(三要素)
1、你是谁？（注册 / 登录 → 验证身份）
2、你怎么证明你是你？（每次请求都带凭证 → session / token）
3、你登出后凭证就作废（登出）
这些事说起来简单，做起来一堆坑：密码要哈希存储（不能明文）、session 要存数据库、cookie 要设 HttpOnly 防 XSS、token 要签名防篡改……better-auth 把这些全部封装好了，你只要几行配置就能用

better-auth 帮你做了什么？
export const auth = betterAuth({
  secret,                                    // ① 签名密钥 这个值在.env里
  baseURL: ...,                              // ② 基础 URL
  database:drizzleAdapter(db, { provider: "sqlite", schema }),       // ③ 接数据库
  emailAndPassword: { enabled: true },       // ④ 开启邮箱密码登录 better-auth 自动提供相关路由的POST请求
  plugins: [bearer()],                       // ⑤ 开启 Bearer Token 模式
  databaseHooks: {...},                      // ⑥ 登录钩子（打日志）
});
drizzleAdapter 是个适配器，把 better-auth 的数据操作翻译成 drizzle 的查询
所以，你不用自己写"插用户""查 session"的 SQL，better-auth 自动干
better-auth 会自动用到你 schema.ts 里那几张表：
user：存用户（邮箱、密码哈希、名字）
session：存登录会话（token、过期时间、属于哪个用户）
account：存第三方登录账号（比如用 Google 登录）
verification：存邮箱验证、重置密码的验证码

plugins: [bearer()],开启 Bearer Token 模式
better-auth 同时支持:
Cookie + Session(默认):凭证存在->浏览器的 Cookie里,每次请求自动带Cookie,适合:Web前端(浏览器自动管理 cookie)
Bearer Token(bearer 插件):凭证存在->前端自己存(localStorage等),每次请求均为Authorization: Bearer <token>,适合于非浏览器客户端，或想手动管理 token
默认情况下 better-auth 用 cookie：登录成功后在响应里 Set-Cookie 种一个 session cookie，浏览器以后每次请求自动带上，后端读 cookie 认出你

加了 bearer() 后，多一种选择：登录成功响应里会返回一个 token，前端把它存起来，以后请求头带 Authorization: Bearer <token>，后端认这个 token。这样即使客户端不是浏览器（比如命令行工具、手机 App）、或者跨域 cookie 不好使时，也能认证

这就是为什么你 server.ts 的 CORS 配置里 allowHeaders 要包含 "Authorization"——因为 bearer token 是放在这个头里的，不放行的话预检过不去

databaseHooks: {
session: {
  create: {
    after: async (row) => {
      console.log(`用户 ${row.userId} 登录`);
    },
  },
},
},
databaseHooks钩子（hook）= "某个时机自动触发的回调"
这里配置的是：每当创建一个 session（即用户登录成功）时，在 session 插入数据库之后，执行这个回调打一条日志
row 就是刚插入的 session 记录，里面有 userId
所以，每次有人登录，服务端控制台会打印 用户xxx登录，这只是个日志，不影响业务逻辑，你可以改成发通知、记登录历史等

```

betterAuth 在这里到底处理啥？

**better-auth 处理"认证"全流程——谁在登录、怎么证明已登录、登出**

- 提供**登录 / 注册 / 登出接口**能力: server.ts中把 `/api/auth/*` 转给 `auth.handler`，better-auth 内部实现了 `/sign-up/email`、`/sign-in/email`、`/sign-out` 等
- **session 存储 + 校验**：auth.ts调用数据库适配器drizzleAdapter---->用户/session 自动存进 SQLite；server.ts中`auth.api.getSession`查当前登录态
- **凭证携带方式**：默认 Cookie + `bearer()` 插件的 Bearer Token，两种都认

```
注册
前端 POST /api/auth/sign-up/email { email, password, name }
   │  被 server.ts:43 的 app.on 转给 auth.handler
   ▼
better-auth 内部：
   1. 校验邮箱格式
   2. 用 bcrypt 把密码哈希（明文密码永不存库！）
   3. 往 user 表插一条记录
   4. 返回成功
```

```
登录
前端 POST /api/auth/sign-in/email { email, password }
   ▼
better-auth 内部：
   1. 按 email 查 user 表
   2. 用 bcrypt 比对密码哈希
   3. 密码对 → 生成一个随机 token
   4. 往 session 表插一条 { token, userId, expiresAt }
   5. 触发 databaseHooks.session.create.after → 打印"用户 xxx 登录"
   6. 响应里 Set-Cookie: session=xxx（HttpOnly）+ 返回 bearer token
   7. 前端收到响应，存好 token（bearer 模式用）
```

```
之后每次请求业务接口
前端 GET /chats
   Cookie: session=xxx        （或 Authorization: Bearer xxx）
   ▼
server.ts:25 鉴权中间件：
   const current = await auth.api.getSession({ headers: c.req.raw.headers });
   ▼
better-auth 内部：
   1. 从 headers 里读 cookie 或 Authorization
   2. 用 secret 验证 token 签名（防伪造）
   3. 查 session 表，确认 token 存在且没过期
   4. 查 user 表，拿到用户信息
   5. 返回 { user, session } 或 null
   ▼
中间件：current 有值 → c.set("userId", current.user.id) → 放行
        current 为 null → 401 未登录
```

```
登出
前端 POST /api/auth/sign-out
   ▼
better-auth 内部：
   1. 读 token
   2. 从 session 表删掉这条记录（或标记过期）
   3. 清 cookie
   ▼
下次请求 → getSession 返回 null → 401
```



```
index.ts 启动
  └─ import "./env" → 加载 .env（必须第一个，否则环境变量读不到）
  └─ serve(app) 启动 HTTP 服务

请求到达 server.ts
  ├─ ① CORS 中间件（所有请求先过，加跨域响应头）
  ├─ ② /api/auth/* → auth.handler(raw) → better-auth 处理登录/注册/登出
  ├─ ③ 鉴权中间件：
  │     /api/auth 开头 → 放行
  │     否则 → getSession 查凭证（Cookie 或 Bearer）
  │              无 → 401 未登录
  │              有 → c.set("userId") 注入用户 id → 放行
  └─ ④ 业务路由：
        GET  /chats              → listChats(userId) 列聊天
        GET  /chats/:id/messages → load(userId, id) 取历史
        POST /messages           → messageTurn(c)           无 chatId：新建聊天
        POST /chats/:id/messages → messageTurn(c, chatId)   有 chatId：续聊
          └─ messageTurn：
               解析 text → startChatTurn（建/校验聊天 + 加 busy 锁）
               → append 存用户消息
               → streamSSE 推 chat 事件 → load 历史 → reply(histories) 调大模型
                 （onDelta 流式推 message 事件，onMessage 存完整消息）
               → 推 done 事件
               → finally: finishChatTurn 解锁
```



```
server.ts (定义两个回调)
   │ 传给
   ▼
tool-agent.ts reply()  ← 在这里调 onMessage
   │ 内部调
   ▼
deepseek.ts callModel()  ← 在这里调 onDelta
```

```
没有 onDelta 时
如果不流式，调用大模型是这样的：
const res = await client.chat.completions.create({ stream: false });
console.log(res.choices[0].message.content);  // 等好几秒，一次性拿到全部
用户体验：发完消息 → 屏幕空白等 3~5 秒 → 突然蹦出一大段文字。这就是传统的"一次性返回"


有了 onDelta 之后
支持 stream 流式模式: 生成一个 token 就推一个 token 过来

let currentFullContent = "";                          // ① 累加器：把碎片拼成完整内容
for await (const chunk of stream) {                   // ② 异步迭代流，每来一块就处理
  const delta = chunk.choices[0]?.delta;
  if (!delta) continue;
  if (delta.content) {                                // ③ 这块是文字内容
    currentFullContent += delta.content;              //    累加到完整内容
    onDelta?.(delta.content);                         // ④ 把这块碎片扔给回调
  }
  // ... 还有 tool_calls 的累加（下面讲）
}
① currentFullContent = ""：一个字符串累加器。因为流式返回的是碎片
第一块"你好"，第二块"，我是"，第三块"助手"），需要把它们拼起来，最后 callModel 才能返回一条完整的 assistant 消息
② for await (const chunk of stream)：stream 是个异步迭代器
每次循环拿到一个 chunk，就是模型推过来的一小段数据
模型一边生成一边推，你的循环一边收一边处理——这就是流式的本质：生产和消费同时进行
③ if (delta.content)：不是每个 chunk 都有文字内容
有的 chunk 只有 tool_calls，有的 chunk 是空的(eg: 流开始/结束的标记)
只有 delta.content 有值时才处理
④ onDelta?.(delta.content)：关键——把这一小段文字碎片传给 onDelta 回调
注意传的是 delta.content(当前这块)，不是 currentFullContent累积的全部
这里 ?. 是可选调用：如果调用方没传 onDelta eg:命令行模式不需要流式，就不调，不报错
onDelta在 callModel 里的调用：
chunk1: delta.content = "你好"     → onDelta("你好")      currentFullContent = "你好"
chunk2: delta.content = "，我是"   → onDelta("，我是")    currentFullContent = "你好，我是"
chunk3: delta.content = "助手"     → onDelta("助手")      currentFullContent = "你好，我是助手"
chunk4: delta.content = "" (空)    → 跳过
chunk5: 流结束
onDelta 传到前端后发生什么：server.ts
async (delta) => {
  await stream.writeSSE({ event: "message", data: JSON.stringify({ text: delta }) });
}
每次 onDelta 触发,就往 SSE 流里写一条 message 事件
前端收到后把 delta 追加到当前回复的末尾——这就是你看到的"AI 一个字一个字往外蹦"的打字机效果
注意：onDelta 推的是碎片，前端要自己 += 拼起来
后端不负责拼，因为拼了反而没用——前端要的就是实时碎片
```

```
没有 onMessage 时
reply 函数内部有个 messages 数组，每轮把模型回复、工具结果 push 进去，再发给下一轮模型。但这些消息只在内存里，请求结束、进程一关就没了 ===> 下次用户回来，历史全丢
const history: Message[] = [];


有了 onMessage 之后
每产生一条完整的消息，就调 onMessage 把它存进数据库
看 tool-agent.ts 里 onMessage 被调用的两个地方:
tool-agent.ts:
const answer = await callModel(messages, tools, onDelta);
注意: 这里的callModel传递的参数 messages：
histories: Message[],
const messages: Message[] = [
    { role: "system", content: SYSTEM_PROMPT },
    ...histories,
  ];
callModel:返回的数据===>answer===>messages.push(answer);
return {
    role: "assistant",
    content: currentFullContent || null,// 所有碎片拼起来的完整文本
    tool_calls: toolCalls.length
      ? toolCalls.map((c) => ({
          id: c.id,
          type: "function" as const,
          function: { name: c.name, arguments: c.args },
        }))
      : undefined,// 工具调用指令（如果有）
  };
// 流式结束，answer 是拼好的完整消息
messages.push(answer);
onMessage?.(answer);                                        // ← 存这条 assistant 消息
callModel 跑完整个流式循环后，返回的 answer 是一条完整的 assistant 消息(deepseek.ts)
这时 onDelta 早就调完了（流式过程中），现在调 onMessage 把这条完整消息存库

调用点 2：工具执行完得到结果后tool-agent.ts
const result = await runTool(call.function.name, args);  // 实际执行工具
const toolMessage: Message = {
  role: "tool",
  tool_call_id: call.id,
  content: JSON.stringify(result),
};
messages.push(toolMessage);
onMessage?.(toolMessage);                                  // ← 存这条 tool 结果消息
如果模型要调工具 eg:查孙悟空的数据，runTool 执行后得到结果，包装成一条 role: "tool" 的消息，也调 onMessage 存库

onMessage 被调用了多少次
每条完整消息一次
注意和 onDelta 的区别:
onDelta：流式过程中，每个文字碎片调一次 可能几十上百次
onMessage：每条完整消息调一次 assistant 回答 1 次 + 每个工具结果 1 次
```

```
时间轴 ──────────────────────────────────────────────────────────────▶

server.ts 调 reply(histories, onDelta, onMessage)
│
▼ tool-agent.ts: messages = [system, ...用户消息]
│
▼ 第 1 轮 while 循环 → callModel(messages, tools, onDelta)
│   │
│   ▼ deepseek.ts: stream: true，开始收流
│   │
│   │   chunk1: delta.content 无，delta.tool_calls[0].name="get_character"  → 累加工具调用，不调 onDelta
│   │   chunk2: delta.tool_calls[0].arguments='{"name":"'                    → 继续累加 args
│   │   chunk3: delta.tool_calls[0].arguments='孙悟空"}'                      → args 累加完成
│   │   chunk4: 流结束
│   │
│   ▼ callModel 返回 answer = {
│   │     role: "assistant",
│   │     content: null,                          ← 这轮模型没说话，只下了工具指令
│   │     tool_calls: [{ id:"call_01", name:"get_character", arguments:'{"name":"孙悟空"}' }]
│   │   }
│   │
│   ▼ tool-agent.ts:37  onMessage(answer)         ← 存这条 assistant 消息（带工具指令）
│   │   （onDelta 这轮一次都没调，因为没有 content 碎片）
│   │
│   ▼ 发现 answer.tool_calls 有内容 → 不 return，进入 for 循环
│   │   runTool("get_character", {name:"孙悟空"}) → 查到结果
│   │   toolMessage = { role:"tool", tool_call_id:"call_01", content:'{"称号":"齐天大圣",...}' }
│   ▼ tool-agent.ts:57  onMessage(toolMessage)    ← 存这条 tool 结果消息
│   │
│   ▼ 回到 while 顶部，第 2 轮 callModel（现在 messages 里有 system+用户+assistant(工具指令)+tool(结果)）
│   │
│   ▼ deepseek.ts: 开始收流
│   │   chunk1: delta.content="孙悟空"     → onDelta("孙悟空")      currentFullContent="孙悟空"
│   │   chunk2: delta.content="的武器是"    → onDelta("的武器是")    currentFullContent="孙悟空的武器是"
│   │   chunk3: delta.content="如意金箍棒"  → onDelta("如意金箍棒")  currentFullContent="孙悟空的武器是如意金箍棒"
│   │   chunk4: 流结束
│   │
│   ▼ callModel 返回 answer = {
│   │     role: "assistant",
│   │     content: "孙悟空的武器是如意金箍棒",   ← 完整文本
│   │     tool_calls: undefined
│   │   }
│   │
│   ▼ tool-agent.ts:37  onMessage(answer)         ← 存这条最终回答
│   ▼ 发现没有 tool_calls → return answer.content  ← 结束
│
▼ server.ts: 推 done 事件

统计这一轮：
onDelta 被调用了 3 次（第 2 轮的 3 个文字碎片）→ 前端逐字显示
onMessage 被调用了 3 次（assistant 工具指令、tool 结果、assistant 最终回答）→ 数据库存了 3 条消息
```

```
tool-agent.ts reply: callModel runTools
tools/index.ts: 工具注册表 runTools

const answer = await callModel(messages, tools, onDelta);
这里的参数很重要
import { runTool, tools } from "../tools";   // ← 拿到 tools 菜单
tool-agent.ts 把完整的 tools 数组（所有可用工具）传给 callModel
deepseek.ts 用 toOpenAITools() 把这个数组转成 OpenAI API 要求的格式，塞进请求的 tools 字段，一股脑全发给模型
模型收到菜单后自己判断用户的问题需不需要调工具、调哪个，然后在响应里返回 tool_calls
deepseek.ts 只负责把模型返回的 tool_calls 收齐累加，返回给 tool-agent.ts
真正"执行"工具的是 tool-agent.ts 调 runTool

问题-->大模型(参数tools[]这里是tools/index.ts, tools[]的数组是ToolDefinition类型：可以告诉模型有哪些tools你可以调用以及根据问题选择啥tools等等)--->tools[填入需要的工具]--->遍历runtools进行执行--->循环, 直到是最终答案
```

```
drizzle 文件夹的产生分两个完全不同的阶段：
开发期：drizzle-kit（命令行工具，跑 npm run db:generate
读 schema.ts → 对比快照 → 生成 drizzle/*.sql + meta/ 快照
时机：你改了表结构后手动跑一次

运行期：drizzle-orm 的 migrate()（db/index.ts:12）
读已存在的 drizzle/ 文件夹 → 把没跑过的 SQL 执行到数据库
时机：每次启动服务时

开发期：你改 schema.ts → 跑 npm run db:generate → drizzle-kit 生成 drizzle/ 文件夹

运行期：启动服务 → db/index.ts 的 migrate() 读取这个已存在的文件夹 → 执行建表 SQL

migrate() 不会生成文件夹，它只消费已经生成好的文件夹
```

```
开发期（一次性）：
  改 schema.ts → npm run db:generate → drizzle-kit 生成 drizzle/ 文件夹（SQL + 快照）

运行期（每次启动）：
  index.ts
    ├─ import "./env" → env.ts → process.loadEnvFile() 加载 .env   ✅
    ├─ import { app } → server.ts
    │     ├─ new Hono()
    │     ├─ CORS 中间件
    │     ├─ /api/auth/* → auth.handler（来自 auth.ts）
    │     │     └─ auth.ts: betterAuth({ database: drizzleAdapter(db) })
    │     │           └─ db/index.ts: 建连接 + migrate() 执行 drizzle/ 里的建表 SQL
    │     ├─ 鉴权中间件 → auth.api.getSession → 注入 userId
    │     └─ 业务路由
    └─ serve(app) 监听 3000

一次发消息请求：
  POST /messages 或 /chats/:id/messages
    └─ server.ts: messageTurn
         ├─ startChatTurn (store.ts)
         │     ├─ 无 chatId → openChat: 生成 id + 插 chats 表 + running Map 加锁  ✅
         │     └─ 有 chatId → getChat: 校验归属 + 查 busy
         ├─ append (store.ts): 存用户消息到 chat_messages 表
         ├─ streamSSE:
         │     ├─ 推 chat 事件
         │     ├─ load (store.ts): 取完整历史 histories
         │     └─ reply(histories, onDelta, onMessage)  ← tool-agent.ts
         │           └─ while 循环:
         │                ① callModel(messages, tools, onDelta)   ← deepseek.ts
         │                     ├─ toOpenAITools(tools) 转格式 → 全发给模型   ⚠️模型自己选工具
         │                     ├─ 流式收 chunk: 累加 content → 调 onDelta(碎片)
         │                     └─ 累加 tool_calls → 返回 answer
         │                ② onMessage(answer) → server.ts append 存库
         │                ③ 有 tool_calls → for 遍历: runTool(name, args)  ← tools/index.ts
         │                     ├─ onMessage(tool结果) → 存库
         │                     └─ 塞回 messages → 回到 ① 下一轮
         │                ④ 无 tool_calls → return 最终答案
         │     ├─ 推 done 事件
         │     └─ finally: finishChatTurn (store.ts) → running Map 解锁
```



一、开发期（一次性，改表结构时才做）

```
你手写/修改 src/db/schema.ts（表定义的唯一真相源）
        │
        ▼  手动执行
npm run db:generate
        │  drizzle-kit 读取 drizzle.config.ts
        │  → 找到 schema: "./src/db/schema.ts" 和 out: "./drizzle"
        │  → 对比 meta/0000_snapshot.json（旧结构）和当前 schema.ts（新结构）
        │  → 生成增量 SQL + 更新快照 + 更新 journal
        ▼
产生 drizzle/ 文件夹：
  ├─ 0000_simple_nextwave.sql      ← 建表 SQL 脚本（给 migrate 执行）
  └─ meta/
      ├─ _journal.json             ← 迁移目录（顺序清单）
      └─ 0000_snapshot.json        ← 当前表结构快照（下次 generate 做 diff）
```

- ⚠️ 注意：**drizzle/ 文件夹是这里生成的，不是运行时自动产生的**
- 运行期的 `migrate()` 只读取这个已存在的文件夹，不生成它

二、运行期·启动链路（每次 `npm run dev` 都走一遍）

```
node 执行 src/index.ts
  │
  ├─ ① import "./env"（必须第一个！）
  │      └─ env.ts: process.loadEnvFile() → 读 .env → 注入 process.env
  │           （之后所有模块才能读到 DEEPSEEK_API_KEY / BETTER_AUTH_SECRET）
  │
  ├─ ② import { app } from "./http/server"
  │      │
  │      ├─ server.ts 顶层代码执行：
  │      │    ├─ new Hono() 创建 app
  │      │    ├─ import { auth } → 触发 auth.ts 顶层执行
  │      │    │     └─ auth.ts: betterAuth({ ... })
  │      │    │           ├─ 从 process.env 读 secret、baseURL（env.ts 已加载好 ✅）
  │      │    │           └─ database: drizzleAdapter(db) → 触发 db/index.ts 顶层执行
  │      │    │                 └─ db/index.ts:
  │      │    │                      ├─ new Database("agent.sqlite") 打开/创建数据库文件
  │      │    │                      ├─ 开 WAL 模式 + 开外键
  │      │    │                      ├─ drizzle(sqlite, { schema }) → 生成 db 实例
  │      │    │                      └─ migrate(db, { migrationsFolder: "./drizzle" })
  │      │    │                           → 读 drizzle/ 里的 SQL → 执行建表（已跑过的跳过）
  │      │    ├─ 注册 CORS 中间件（所有请求先过）
  │      │    ├─ 注册 /api/auth/* → auth.handler（登录/注册/登出，better-auth 全包）
  │      │    ├─ 注册鉴权中间件 → auth.api.getSession 查登录态 → 注入 userId
  │      │    └─ 注册业务路由 /chats、/messages 等
  │      │
  └─ ③ serve({ fetch: app.fetch, port: 3000 }) → 启动 HTTP 服务，开始监听
```

**启动完成后，进程里常驻的东西：**

- `db` 实例（连着 `agent.sqlite`）
- `auth` 实例（better-auth，连着同一份 db）
- `app`（Hono，挂着所有中间件和路由）
- `running` Map（store.ts 的内存锁，初始为空）
- 大模型 client（deepseek.ts 顶层 `new OpenAI(...)`，apiKey 已从 env 读到）

三、运行期·单次请求闭环（用户发一条消息）

以**新用户第一条消息**为例（`POST /messages`，无 chatId）

```
前端 POST http://localhost:3000/messages
  body: { "text": "孙悟空的武器是什么？" }
  headers: Cookie（登录态）或 Authorization: Bearer xxx
        │
        ▼
  ┌─────────────────────────────────────────────────────────┐
  │ Hono 中间件链（按注册顺序）                              │
  ├─────────────────────────────────────────────────────────┤
  │ ① CORS 中间件 → 加跨域响应头（Origin/Credentials/Methods/Headers）│
  │ ② 不是 /api/auth → 跳过                                │
  │ ③ 鉴权中间件 → auth.api.getSession(headers)             │
  │      有 session → c.set("userId", id) → await next()   │
  │      无 session → 401 未登录（链路在此终止）            │
  │ ④ 业务路由 POST /messages → messageTurn(c)             │
  └─────────────────────────────────────────────────────────┘
        │
        ▼
  ┌─────────────────────────────────────────────────────────┐
  │ messageTurn (server.ts)                                 │
  ├─────────────────────────────────────────────────────────┤
  │ 1. 解析 body JSON，校验 text 非空（非法 → 400）         │
  │ 2. startChatTurn(userId, undefined)   ← store.ts        │
  │      无 chatId → openChat:                              │
  │        ├─ id = crypto.randomUUID()                      │
  │        ├─ INSERT INTO chats (id, user_id, created_at)   │
  │        └─ running.set(id, true)   ← 内存加锁（防并发） │
  │      返回 { ok:true, chat:{id}, created:true }          │
  │ 3. append(userId, id, { role:"user", content:text })    │
  │      INSERT INTO chat_messages → 存用户消息             │
  │ 4. return streamSSE(c, ...)   ← 建立 SSE 长连接         │
  │      │                                                   │
  │      ├─ 推 chat 事件 { chatId: id }   （前端拿到 id）   │
  │      ├─ histories = load(userId, id)   ← store.ts       │
  │      │      SELECT * FROM chat_messages WHERE chatId=id │
  │      │      → 含刚存的用户消息（JSON.parse 还原）       │
  │      │                                                   │
  │      └─ reply(histories, onDelta, onMessage)            │
  │           ↓ 进入 tool-agent.ts 循环                     │
  └─────────────────────────────────────────────────────────┘
        │
        ▼
  ┌─────────────────────────────────────────────────────────┐
  │ reply 循环 (tool-agent.ts)   while (true)              │
  ├─────────────────────────────────────────────────────────┤
  │ 初始 messages = [{ role:"system", content: SYSTEM_PROMPT },
  │                  ...histories]   （含用户问题）         │
  │                                                          │
  │ ┌───── 每一轮 ─────────────────────────────────────┐    │
  │ │ ① callModel(messages, tools, onDelta)            │    │
  │ │      │                                            │    │
  │ │      ▼ deepseek.ts                               │    │
  │ │   ├─ toOpenAITools(tools) 转格式                 │    │
  │ │   │   （tools 来自 tool-agent import 的全部菜单）│    │
  │ │   ├─ client.chat.completions.create({            │    │
  │ │   │      model, messages, tools, stream:true })  │    │
  │ │   │   → 请求发给 DeepSeek API（模型自己选工具）  │    │
  │ │   │                                              │    │
  │ │   ├─ for await (chunk of stream):                │    │
  │ │   │   ├─ chunk 有 content → currentFullContent   │    │
  │ │   │   │   += 碎片; onDelta(碎片) （打字机）      │    │
  │ │   │   └─ chunk 有 tool_calls → 按 index 累加     │    │
  │ │   │       id/name/arguments（也是流式的）        │    │
  │ │   │                                              │    │
  │ │   └─ return answer = {                           │    │
  │ │          role:"assistant",                       │    │
  │ │          content: currentFullContent || null,    │    │
  │ │          tool_calls: 拼好的工具指令 或 undefined  │    │
  │ │        }                                         │    │
  │ │                                                   │    │
  │ │ ② messages.push(answer)                          │    │
  │ │    onMessage(answer) → server.ts:                │    │
  │ │      append(userId, id, answer) 存库             │    │
  │ │                                                   │    │
  │ │ ③ if (answer.tool_calls) {  → 需要调工具          │    │
  │ │      for (const call of answer.tool_calls) {     │    │
  │ │        args = JSON.parse(call.function.arguments)│    │
  │ │        result = runTool(call.function.name, args)│    │
  │ │          ↓ tools/index.ts                        │    │
  │ │          allTools.find(t => 名字匹配)            │    │
  │ │          → 执行 t.run(args)（如 fetch 查角色）   │    │
  │ │        toolMsg = { role:"tool", tool_call_id,    │    │
  │ │                     content: JSON.stringify(result) }│
  │ │        messages.push(toolMsg)                    │    │
  │ │        onMessage(toolMsg) → append 存库          │    │
  │ │      }                                           │    │
  │ │      → 回到 ① 下一轮（带着工具结果再问模型）      │    │
  │ │    } else {  → 最终答案                           │    │
  │ │      return answer.content   ← 跳出循环          │    │
  │ │    }                                             │    │
  │ └──────────────────────────────────────────────────┘    │
  └─────────────────────────────────────────────────────────┘
        │  reply 返回
        ▼
  ┌─────────────────────────────────────────────────────────┐
  │ messageTurn 收尾 (server.ts)                            │
  ├─────────────────────────────────────────────────────────┤
  │ 推 done 事件   （前端知道这轮结束）                     │
  │ catch: 出错 → 推 error 事件 + 打日志                    │
  │ finally: finishChatTurn(id)   ← store.ts               │
  │          running.delete(id)   ← 内存解锁（必执行！）    │
  │ SSE 连接关闭                                            │
  └─────────────────────────────────────────────────────────┘
        │
        ▼
  前端收到完整回复，聊天记录已持久化到 agent.sqlite
  下次刷新 → GET /chats 和 GET /chats/:id/messages 能恢复
```

四、全链路文件职责一览

```
┌──────────────────┬──────────────────────────────────────────────┐
│ 文件             │ 职责                                         │
├──────────────────┼──────────────────────────────────────────────┤
│ .env             │ 配置：API Key、auth secret、URL              │
│ src/env.ts       │ 启动时加载 .env 到 process.env（必须最先跑） │
│ src/index.ts     │ 入口：import env → 拿 app → serve 启动       │
│ src/db/schema.ts │ 表定义（user/session/chats/chat_messages）   │
│ drizzle/*        │ 生成的建表 SQL + 快照（开发期产物）          │
│ src/db/index.ts  │ 建 SQLite 连接 + migrate 执行建表 + 导出 db  │
│ src/auth/auth.ts │ betterAuth 实例：登录/注册/session/钩子      │
│ src/http/server.ts │ Hono 应用：CORS/鉴权/路由/SSE 编排         │
│ src/chats/store.ts │ 数据层：聊天 CRUD + running 内存锁         │
│ src/agents/tool-agent.ts │ 协调层：reply 循环，调度模型和工具   │
│ src/models/deepseek.ts  │ 模型层：调 API、流式收 chunk、累加     │
│ src/tools/index.ts      │ 工具注册表：tools 菜单 + runTool 执行 │
│ src/tools/get-character.ts │ 具体工具实现                       │
│ src/agents/chat.ts │ ❌ 死代码，旧版无工具 reply，未被引用       │
└──────────────────┴──────────────────────────────────────────────┘
```



index.ts---->env.ts---->.env---->server.ts---->auth.ts---->通过drizzleAdapter: db/index.ts--->这里分为 开发期生成 `drizzle/*.sql + meta/ 快照` 与 运行期生成`最新版本的数据库`---->server.ts-->store.ts(startChatTurn:如果!chatId--->openChat产生一个 id,并且把这个插入db数据库并且设置map通过set----> getChat(userId, chatId))-->server.ts-->store.ts(append)--->server.ts-->store.ts(laod)--->server.ts-->tool-agent.ts--->deepseek.ts(同时把`大模型填入对应需要用的工具`返回給tool-agent)--->tool-agent.ts--->tools/index.ts--->tools.的具体工具---->server.ts--->store.ts(append)---->server.ts--->store.ts(finishChatTurn)--->index.ts  





