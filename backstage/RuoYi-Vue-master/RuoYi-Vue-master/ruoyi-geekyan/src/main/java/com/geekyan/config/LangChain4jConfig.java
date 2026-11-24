package com.geekyan.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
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

    // TODO: QdrantEmbeddingStore Bean（由 manager/rag 的 QdrantVectorManager 封装增删改查）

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
