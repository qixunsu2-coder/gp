config/

LangChain4j 模型配置、安全配置、线程池、启动连通性验证

controller/admin/

后台管理端接口（知识库切片查看、重新向量化）

controller/app/

C 端用户接口（AI 对话、知识库上传、练习/复习）

controller/

公共接口（AI 连通性验证、访客接口）

service/impl/

业务逻辑实现（对话、知识库、复习三大 Service）

manager/ai/

LangChain4j AiServices 智能体 + 工具集（@Tool）

manager/rag/

RAG 核心流水线：文档切分 → 向量化 → 向量库存储

domain/entity/

数据库实体：会话、文档、切片、练习记录、复习计划

`domain/dto/` / `domain/vo/`

前后端数据传输对象、视图对象

enums/

文档状态、科目代码等枚举

constant/

RAG 参数常量（TopK=5、阈值=0.6、切片大小=800）

mapper/

MyBatis-Plus 



① 知识库 RAG 流水线 `GyKbService` + `RAG Manager`

```tex
service/impl/GyKbServiceImpl.uploadDocument() 

用户上传 PDF/Word/Markdown
        ↓
  DocSplitManager  按 800 字符切分，100 字符重叠
        ↓
  EmbeddingManager  调用 EmbeddingModel 把切片文本变成向量 (多维数组)
        ↓
  QdrantVectorManager  写入 Qdrant 向量库 (collection: geekyan_knowledge)
        ↓
  GyKbDocument 状态流转 (解析中 → 已入库)
```

② AI 对话 / 导学答疑（`GyAiChatService` + `GeekYanAssistant`）

```
manager/ai/GeekYanAssistant 是一个 Java 接口
通过 @SystemMessage + @UserMessage 注解让 LangChain4j 自动生成 AI 代理——这就是声明式 AI 编程

manager/ai/StudyAgentTools
用 @Tool 注解标注了两个工具方法：searchKnowledgeBase() 和 queryStudyProfile()——大模型在回答时可以自动调用这些工具，这就是 AI Agent 的能力

用户提问 → 系统先做 RAG 检索 → 把召回的知识片段塞进 Prompt → 调用大模型 → 返回回答

用户提问 "什么是递归？"
        ↓
  GyAiChatServiceImpl.sendMessage()
        ↓
  QdrantVectorManager.search()  向量相似度检索 (topK=5, score≥0.6)
        ↓
  GeekYanAssistant.chat()  AiServices 代理，带 SystemMessage
        ↓
  调用 DeepSeek API 返回答案
```

③ 复习与学情分析（`GyReviewService`）

```
基于艾宾浩斯记忆曲线的复习间隔算法 + 三级学情聚合（掌握/薄弱/未学），生成学情看板
```



LangChain4j 核心概念讲解

1. LangChain4j 是什么？一句话说清楚

> **LangChain4j 是 Java 版的 LangChain**——一个让你用极少的代码就能把 LLM（大语言模型）能力**集成到 Java 应用**中的库

你可以把它理解成 **"Java 世界里的 Spring Boot for AI"**

`Spring Boot 让你少写配置就能快速搭建 Web 服务`，LangChain4j 让你少写代码就能快速搭建 AI 功能

**它不是一个"企业级架构"，而是一个 SDK / 库**，你把它作为依赖引入项目，然后调用它的 API 来实现 AI 功能，`它本身不提供运行时，它帮你简化与各种 AI 服务的对接`

2. 它解决什么问题？

```
如果没有 LangChain4j，你要做 AI 对话功能得：
// 没 LangChain4j 的痛苦写法
HttpClient client = HttpClient.newHttpClient();
HttpRequest request = HttpRequest.newBuilder()
    .uri(URI.create("https://api.deepseek.com/v1/chat/completions"))
    .header("Authorization", "Bearer sk-xxx")
    .header("Content-Type", "application/json")
    .POST(HttpRequest.BodyPublishers.ofString(
        "{\"model\":\"deepseek-chat\",\"messages\":[{\"role\":\"system\",\"content\":\"你是助手\"},{\"role\":\"user\",\"content\":\"你好\"}]}"
    ))
    .build();
HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
// 然后手动解析 JSON、处理 token 计数、处理流式输出、处理超时……
// 想换模型？换 API？每个 API 返回格式不一样，又要重写一遍
```

```
有了 LangChain4j，你项目里是这样写的：
// 你项目 GeekYanAssistant.java:15-19
@SystemMessage("你是极研AI学习助手，专注于为考研/学习者提供知识点讲解与答疑。")
String chat(@UserMessage String message);
// 就这么简单！LangChain4j 在后台帮你做了 HTTP 请求、JSON 序列化、错误处理……
```

3. 三大核心依赖分别是什么？

```
<!-- pom.xml:99-111 -->
<dependency>dev.langchain4j:langchain4j</dependency>          <!-- 核心抽象层 -->
<dependency>dev.langchain4j:langchain4j-open-ai</dependency>  <!-- OpenAI 兼容模型实现 -->
<dependency>dev.langchain4j:langchain4j-qdrant</dependency>  <!-- Qdrant 向量库实现 -->
```

`langchain4j` — 核心抽象层

定义了统一的接口，让上层代码不关心底层用的是哪家的 AI 服务:

ChatModel:  同步对话模型

StreamingChatModel: 流式对话模型（打字机效果）

EmbeddingModel: 把文本变成向量

EmbeddingStore: 向量存储与相似度检索

AiServices: 声明式 AI 代理（最强大的功能）

@Tool: 让大模型调用 Java 方法

@MemoryId: 多轮对话记忆

`langchain4j-open-ai` — OpenAI 兼容协议实现

因为全世界几乎所有大模型厂商都**兼容 OpenAI 的 API 格式**（DeepSeek、智谱、通义、Kimi……），所以 LangChain4j 只要实现一套 `OpenAiChatModel`，就能对接几乎所有主流模型

```
@Bean
public ChatModel chatModel() {
    return OpenAiChatModel.builder()
        .baseUrl("https://api.deepseek.com/v1")  // DeepSeek 的地址
        .apiKey("sk-xxx")                          // 你的 API Key
        .modelName("deepseek-chat")                // 模型名
        .timeout(Duration.ofSeconds(60))
        .build();
    // 虽然类名叫 OpenAiChatModel，但 baseUrl 换成 DeepSeek 就对接 DeepSeek 了
}
```

`langchain4j-qdrant` — Qdrant 向量库实现

Qdrant 是一个**向量数据库**（专门存向量做相似度搜索的数据库）。LangChain4j 提供了 `QdrantEmbeddingStore` 实现 `EmbeddingStore` 接口，让你存和搜向量就像用 JPA 存对象一样简单

4. LangChain4j 的核心使用模式（结合你的项目代码）

```
模式一：声明式 AI 代理（AiServices）
// GeekYanAssistant.java:10-19
public interface GeekYanAssistant {
    
    @SystemMessage("你是极研AI学习助手...")
    String chat(@UserMessage String message);
}

// 在配置类或 Service 中创建代理
GeekYanAssistant assistant = AiServices.builder(GeekYanAssistant.class)
    .chatModel(chatModel)          // 注入 LangChain4jConfig 里的 ChatModel
    .build();

// 使用 — 就像调用普通 Java 方法
String answer = assistant.chat("什么是快速排序？");
// LangChain4j 自动把 message 包成 JSON 请求发给 DeepSeek，解析结果返回

```
```
模式二：AiServices + @Tool（AI Agent）
// StudyAgentTools.java:15-19
@Component
public class StudyAgentTools {
    
    @Tool("根据问题检索知识库中相关的学习资料片段")  // 这个描述告诉大模型"什么时候该用这个工具"
    public String searchKnowledgeBase(String question) {
        return qdrantVectorManager.search(question);  // 真实业务逻辑
    }
}

// 把工具绑定到 Assistant
GeekYanAssistant assistant = AiServices.builder(GeekYanAssistant.class)
    .chatModel(chatModel)
    .tools(new StudyAgentTools())   // 注册工具
    .build();

// 调用时，大模型觉得需要查知识库就会自动调用 searchKnowledgeBase()
assistant.chat("帮我找一下关于数据结构二叉树的资料");
```
```
模式三：RAG 检索增强生成 
RAG = Retrieval-Augmented Generation，解决的是"大模型瞎编"的问题

┌─────────────┐     ┌──────────────────────────┐     ┌─────────────┐
│  用户提问    │ ──→ │  1. Embedding向量化       │ ──→ │  Qdrant向量库 │
│ "什么是递归" │     │  2. 相似度搜索 (topK=5)   │     │  召回知识片段 │
└─────────────┘     └──────────────────────────┘     └──────┬──────┘
                                                             │
                          ┌──────────────────────────────────┘
                          ↓
               ┌───────────────────────────────┐
               │  把召回片段拼进 Prompt         │
               │  SystemMessage + 知识库上下文  │
               │  + 用户问题 → 发给大模型       │
               └───────────────────────────────┘
                          │
                          ↓
               ┌───────────────────────────────┐
               │  大模型基于你的知识来回答      │
               │  不会瞎编，回答有据可依        │
               └───────────────────────────────┘
               
代码对应：EmbeddingManager 做向量化，QdrantVectorManager 做存储和检索，GyAiChatServiceImpl.sendMessage() 里会把检索结果拼进 Prompt
```

```
模式四：流式输出（打字机效果）
 LangChain4jConfig.java
@Bean
public StreamingChatModel streamingChatModel() {
    return OpenAiStreamingChatModel.builder()
        .baseUrl(chatApiUrl)
        .apiKey(chatApiKey)
        .modelName(chatModelName)
        .timeout(Duration.ofSeconds(60))
        .build();
}

// 流式调用示例
StreamingChatModel model = streamingChatModel();
model.chat("什么是递归？", new TokenStream() {
    @Override
    public TokenStream onPartialResponse(String token) {
        // 每收到一个 token 就会回调，前端用 SSE 实时显示
        System.out.print(token);
        return this;
    }
    @Override
    public TokenStream onCompleteResponse(TokenStream response) { return this; }
    @Override
    public TokenStream onError(Throwable error) { return this; }
    @Override
    public void start() {}
});
```

```
┌─────────────────────────────────────────────────────────────┐
│                    ruoyi-geekyan 业务层                      │
│  GyAiChatServiceImpl / GyKbServiceImpl / GyReviewServiceImpl│
│  Controller: /app/ai/chat, /app/kb, /admin/kb               │
└──────────────────────────────┬──────────────────────────────┘
                               │ 调用
┌──────────────────────────────▼──────────────────────────────┐
│                  LangChain4j 核心抽象层                      │
│  ┌─────────┐  ┌────────────┐  ┌──────────────┐  ┌─────────┐ │
│  │ AiService│ │ ChatModel   │ │ EmbeddingModel│ │ @Tool   │ │
│  │ (声明式) │ │ (对话模型)   │ │ (向量化)      │ │ (工具)  │ │
│  └────┬────┘  └─────┬──────┘  └──────┬───────┘  └────┬────┘ │
└───────┼─────────────┼─────────────────┼───────────────┼──────┘
        │             │                 │               │
┌───────▼──────┐ ┌────▼─────┐ ┌────────▼──────┐ ┌──────▼───────┐
│langchain4j   │ │langchain4│ │langchain4j    │ │  其他可选      │
│-open-ai      │ │j-open-ai │ │-qdrant        │ │  langchain4j  │
│(ChatModel实现)│ │(Stream)  │ │(EmbeddingStore)│ │  -dashscope  │
└───────┬──────┘ └────┬─────┘ └────────┬──────┘ │  -ollama     │
        │             │                 │        │  -vertex-ai  │
┌───────▼──────┐ ┌────▼─────┐ ┌────────▼──────┐ └──────────────┘
│ DeepSeek API │ │ DeepSeek │ │  Qdrant       │
│ (或其他兼容)  │ │ 流式 API  │ │ 向量数据库     │
└──────────────┘ └──────────┘ └───────────────┘
```

