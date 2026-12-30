package com.geekyan.config;

import com.geekyan.constant.RagConstants;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * LangChain4j 核心配置：手动注册对话模型（同步/流式）、向量模型。
 * 不使用 langchain4j-spring-boot-starter，兼容 Spring Boot 2.5.15。
 */
@Configuration
public class LangChain4jConfig {

    private static final Logger log = LoggerFactory.getLogger(LangChain4jConfig.class);

    /** 读取 application-geekyan.yml 中现有的 DeepSeek 配置，Key 不硬编码 */
    @Value("${geekyan.deepseek.api-url}")
    private String chatApiUrl;

    @Value("${geekyan.deepseek.api-key}")
    private String chatApiKey;

    @Value("${geekyan.deepseek.model}")
    private String chatModelName;

    @Value("${geekyan.embedding.api-url}")
    private String embeddingApiUrl;

    @Value("${geekyan.embedding.api-key}")
    private String embeddingApiKey;

    @Value("${geekyan.embedding.model}")
    private String embeddingModelName;

    @Value("${geekyan.qdrant.host:127.0.0.1}")
    private String qdrantHost;

    @Value("${geekyan.qdrant.port:6334}")
    private int qdrantPort;

    @Value("${geekyan.qdrant.use-tls:false}")
    private boolean qdrantUseTls;

    @Value("${geekyan.qdrant.collection:geekyan_knowledge}")
    private String qdrantCollection;

    /**
     * 同步对话模型（DeepSeek，OpenAI 兼容协议），超时 60 秒
     */
    @Bean
    public ChatModel chatModel() {
        return OpenAiChatModel.builder()
                .baseUrl(toBaseUrl(chatApiUrl))
                .apiKey(chatApiKey)
                .modelName(chatModelName)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    /**
     * 流式对话模型（SSE 场景用），超时 60 秒
     */
    @Bean
    public StreamingChatModel streamingChatModel() {
        return OpenAiStreamingChatModel.builder()
                .baseUrl(toBaseUrl(chatApiUrl))
                .apiKey(chatApiKey)
                .modelName(chatModelName)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    /**
     * 文本向量化模型
     */
    @Bean
    public EmbeddingModel embeddingModel() {
        return OpenAiEmbeddingModel.builder()
                .baseUrl(toBaseUrl(embeddingApiUrl))
                .apiKey(embeddingApiKey)
                .modelName(embeddingModelName)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    /**
     * Qdrant 向量库（gRPC 6334）。
     * payloadTextKey 固定为 "text"，与 QdrantVectorManager 的元数据键名区分开，避免正文覆盖元数据。
     * 启动时校验 collection 是否存在，不存在则按当前向量模型维度自动创建（Cosine 距离）。
     */
    @Bean
    public EmbeddingStore<TextSegment> embeddingStore(EmbeddingModel embeddingModel) {
        ensureCollection(embeddingModel.dimension());
        return QdrantEmbeddingStore.builder()
                .host(qdrantHost)
                .port(qdrantPort)
                .useTls(qdrantUseTls)
                .collectionName(qdrantCollection)
                .payloadTextKey(RagConstants.PAYLOAD_TEXT_KEY)
                .build();
    }

    /**
     * 确保 collection 存在（维度取 embedding 模型实际维度，避免写入时维度不一致）
     */
    private void ensureCollection(int dimension) {
        QdrantClient client = new QdrantClient(
                QdrantGrpcClient.newBuilder(qdrantHost, qdrantPort, qdrantUseTls).build());
        try {
            boolean exists = client.collectionExistsAsync(qdrantCollection).get();
            if (exists) {
                log.info("Qdrant collection 已存在：{}", qdrantCollection);
                return;
            }
            client.createCollectionAsync(qdrantCollection, VectorParams.newBuilder()
                    .setSize(dimension)
                    .setDistance(Distance.Cosine)
                    .build()).get();
            log.info("Qdrant collection 创建成功：{}（dim={}，Cosine）", qdrantCollection, dimension);
        } catch (Exception ex) {
            throw new IllegalStateException("Qdrant collection 初始化失败：" + qdrantCollection, ex);
        } finally {
            client.close();
        }
    }

    /**
     * yml 中存的是完整端点（…/v1/chat/completions），
     * langchain4j 的 baseUrl 需要不含 /chat/completions 的根路径
     */
    private String toBaseUrl(String endpointUrl) {
        String url = endpointUrl;
        if (url.endsWith("/chat/completions")) {
            url = url.substring(0, url.length() - "/chat/completions".length());
        }
        return url.replaceAll("/$", "");
    }
}