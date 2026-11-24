package com.geekyan.manager.rag;

import org.springframework.stereotype.Component;

/**
 * Qdrant 向量库增删改查封装。
 */
@Component
public class QdrantVectorManager {

    /**
     * 按文档写入向量切片（覆盖式：先删旧再写新）
     */
    public void upsertDocChunks(Long docId, java.util.List<String> chunks) {
        // TODO: EmbeddingManager 向量化后批量写入 Qdrant collection
    }

    /**
     * 删除指定文档的全部向量
     */
    public void deleteDocVectors(Long docId) {
        // TODO: 按 docId metadata 过滤删除
    }

    /**
     * 相似度检索
     *
     * @param topK      召回条数（默认 RagConstants.RAG_TOP_K）
     * @param minScore  相似度阈值（默认 RagConstants.RAG_SCORE_THRESHOLD）
     */
    public java.util.List<String> search(Long userId, Long subjectId, String query, int topK, double minScore) {
        // TODO: 构造 Filter 按用户/科目过滤后检索
        return java.util.Collections.emptyList();
    }
}
