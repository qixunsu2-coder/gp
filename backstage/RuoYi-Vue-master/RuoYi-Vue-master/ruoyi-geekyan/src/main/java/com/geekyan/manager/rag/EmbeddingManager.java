package com.geekyan.manager.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Embedding 向量化封装：切片文本 -> 向量。
 */
@Component
public class EmbeddingManager {

    @Autowired
    private EmbeddingModel embeddingModel;

    /**
     * 批量向量化切片文本
     */
    public List<Embedding> embedAll(List<String> texts) {
        List<TextSegment> segments = texts.stream()
                .map(TextSegment::from)
                .toList();
        // TODO: 实现真实批量向量化调用
        return embeddingModel.embedAll(segments).content();
    }
}
