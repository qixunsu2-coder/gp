package com.geekyan.manager.rag;

import com.geekyan.constant.RagConstants;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Embedding 向量化封装：切片文本 -> 向量。
 * <p>
 * 与旧实现相比补了三件事：
 * 1. 分批（RagConstants.EMBED_BATCH_SIZE），避免一次性提交全量切片压垮模型服务；
 * 2. 失败重试（RagConstants.EMBED_MAX_RETRY），带指数退避；
 * 3. 空白文本兜底，保证「输入条数 == 输出向量条数」，调用方可按 index 一一对应回填。
 */
@Component
public class EmbeddingManager {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingManager.class);

    /** 空白文本的兜底占位，保证向量条数与输入严格 1:1 对齐 */
    private static final String BLANK_PLACEHOLDER = "\u0020";

    @Autowired
    private EmbeddingModel embeddingModel;

    /**
     * 批量向量化切片文本（输出顺序与输入严格一致）
     */
    public List<Embedding> embedAll(List<String> texts) {
        List<Embedding> result = new ArrayList<>();
        if (texts == null || texts.isEmpty()) {
            return result;
        }
        int batchSize = RagConstants.EMBED_BATCH_SIZE;
        for (int start = 0; start < texts.size(); start += batchSize) {
            int end = Math.min(start + batchSize, texts.size());
            result.addAll(embedBatchWithRetry(texts.subList(start, end)));
        }
        return result;
    }

    /**
     * 单条文本向量化
     */
    public Embedding embed(String text) {
        List<Embedding> embeddings = embedAll(java.util.Collections.singletonList(text));
        if (embeddings.isEmpty()) {
            throw new IllegalStateException("向量化结果为空，请检查 embedding 服务是否可用");
        }
        return embeddings.get(0);
    }

    /**
     * 向量维度（首次灌库前用它校验 collection 维度，避免维度不一致写入失败）
     */
    public int dimension() {
        return embeddingModel.dimension();
    }

    /**
     * 单批向量化，失败按指数退避重试
     */
    private List<Embedding> embedBatchWithRetry(List<String> batch) {
        List<TextSegment> segments = new ArrayList<>(batch.size());
        for (String text : batch) {
            String body = text == null ? "" : text.trim();
            segments.add(TextSegment.from(body.isEmpty() ? BLANK_PLACEHOLDER : body));
        }

        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= RagConstants.EMBED_MAX_RETRY; attempt++) {
            try {
                List<Embedding> embeddings = embeddingModel.embedAll(segments).content();
                if (embeddings != null && embeddings.size() == segments.size()) {
                    return embeddings;
                }
                lastError = new IllegalStateException("向量条数不匹配：期望 "
                        + segments.size() + "，实际 " + (embeddings == null ? 0 : embeddings.size()));
            } catch (RuntimeException ex) {
                lastError = ex;
            }
            log.warn("向量化第 {} 次失败（批大小 {}）：{}", attempt, batch.size(),
                    lastError == null ? "" : lastError.getMessage());
            if (attempt < RagConstants.EMBED_MAX_RETRY) {
                sleepQuietly(1000L * attempt);
            }
        }
        throw new IllegalStateException("向量化连续失败 " + RagConstants.EMBED_MAX_RETRY + " 次",
                lastError);
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}