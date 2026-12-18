ruoyi-geekyan/
├── pom.xml                          # 引入 langchain4j、langchain4j-open-ai、langchain4j-qdrant
└── src/main/
├── java/com/geekyan/
│   ├── config/                  # 配置类（保留现有3个 + ★新增 LangChain4jConfig、ThreadPoolConfig）
│   ├── controller/
│   │   ├── VisitorController.java   # 【原有登录，保持不动】
│   │   ├── app/                 # ★ C端小程序/H5接口（GyAiChatController、GyKbController、GyReviewController...）
│   │   └── admin/               # ★ 若依管理后台接口（GyAdminKbController，管切片查看/重向量化）
│   ├── service/                 # ★ 业务逻辑接口（按业务域命名，如 IGyAiChatService）
│   │   └── impl/                # ★ 业务逻辑实现（编排核心流程、自适应复习算法、三级学情计算）
│   ├── manager/                 # ★ 【企业级亮点】第三方能力与AI引擎封装层
│   │   ├── ai/                  #    LangChain4j 智能体接口(GeekYanAssistant)、@Tool 工具集(StudyAgentTools)
│   │   └── rag/                 #    文档切分、Embedding 向量化、Qdrant 增删改查封装
│   ├── mapper/                  # ★ MyBatis-Plus Mapper 接口（继承 BaseMapper，与旧 mapper 共存）
│   ├── domain/                  # ★ 新业务数据模型（与旧根目录的 entity/dto/vo 自然隔离！）
│   │   ├── entity/              #    对应 MySQL gy_* 表的实体类
│   │   ├── dto/                 #    前端请求入参（如 ChatSendDto、PracticeSubmitDto）
│   │   └── vo/                  #    前端展示返回（如 SessionVo、AnalyticsDashboardVo）
│   ├── enums/                   # ★ 业务枚举（SubjectCodeEnum、DocStatusEnum、ErrorTypeEnum）
│   ├── constant/                # ★ 业务常量（RAG 默认 Top-K、相似度阈值、复习基础间隔数组）
│   ├── task/                    # 定时任务（复用现有目录，后续放每日学情统计/复习提醒任务）
│   └── util/                    # 工具类（复用现有目录，放 Markdown 清洗工具等）
└── resources/
├── mapper/                  # MyBatis XML 文件（复杂学情聚合 SQL 写这里）
└── application-geekyan.yml  # 业务配置（DeepSeek/GLM Key、Qdrant 地址等）

ruoyi-geekyan/
├── pom.xml                              # 新增 langchain4j-bom 1.24.0 + core/open-ai/qdrant 依赖
└── src/main/
├── java/com/geekyan/
│   ├── config/
│   │   ├── GeekyanSecurityConfig.java       
│   │   ├── LangChain4jConfig.java            ★ ChatModel + EmbeddingModel Bean
│   │   └── ThreadPoolConfig.java             ★ geekyanExecutor 异步线程池
│   ├── controller/
│   │   ├── VisitorController.java            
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
│   ├── task/        
│   └── util/        MarkdownCleanUtil（文本清洗）
└── resources/
├── mapper/              
└── application-geekyan.yml  新增 embedding / qdrant / rag 三段配置