目录框架

```
ruoyi-geekyan/
├── pom.xml                              # 新增 langchain4j-bom 1.24.0 + core/open-ai/qdrant 依赖
└── src/main/
    ├── java/com/geekyan/
    │   ├── config/
    │   │   ├── GeekyanSecurityConfig.java        （原有，未动）
    │   │   ├── LangChain4jConfig.java            ★ ChatModel + EmbeddingModel Bean
    │   │   └── ThreadPoolConfig.java             ★ geekyanExecutor 异步线程池
    │   ├── controller/
    │   │   ├── VisitorController.java            （原有登录，未动）
    │   │   ├── app/     GyAiChatController / GyKbController / GyReviewController
    │   │   └── admin/   GyAdminKbController（切片查看、重新向量化）
    │   ├── service/
    │   │   ├── IGyAiChatService / IGyKbService / IGyReviewService
    │   │   └── impl/    GyAiChatServiceImpl / GyKbServiceImpl / GyReviewServiceImpl
    │   ├── manager/
    │   │   ├── ai/      GeekYanAssistant（@SystemMessage 智能体接口）、StudyAgentTools（@Tool 工具集）
    │   │   └── rag/     DocSplitManager（切分）、EmbeddingManager（向量化）、QdrantVectorManager（向量库增删改查）
    │   ├── mapper/      5 个 BaseMapper 接口（Session/Document/Chunk/ReviewPlan/PracticeRecord）
    │   ├── domain/
    │   │   ├── entity/  GyAiSession、GyKbDocument、GyKbChunk、GyReviewPlan、GyPracticeRecord
    │   │   ├── dto/     ChatSendDto、PracticeSubmitDto
    │   │   └── vo/      SessionVo、AnalyticsDashboardVo（含三级学情结构）
    │   ├── enums/       SubjectCodeEnum、DocStatusEnum、ErrorTypeEnum
    │   ├── constant/    RagConstants（Top-K=5、阈值0.6）、ReviewConstants（间隔数组 1/2/4/7/15/30 天）
    │   ├── task/        （空目录，待放定时任务）
    │   └── util/        MarkdownCleanUtil（文本清洗）
    └── resources/
        ├── mapper/               （空目录，复杂学情聚合 SQL 待放）
        └── application-geekyan.yml  新增 embedding / qdrant / rag 三段配置
```

