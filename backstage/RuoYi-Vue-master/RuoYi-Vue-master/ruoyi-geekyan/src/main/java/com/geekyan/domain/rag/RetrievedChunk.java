package com.geekyan.domain.rag;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 检索命中的切片载体：用于拼装提示词与写入 retrieved_chunks_json。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RetrievedChunk {

    /** 知识块ID（gy_kb_chunk.chunk_id） */
    private Long chunkId;

    /** 所属文档ID */
    private Long docId;

    /** 原始文件名（展示给用户的出处） */
    private String fileName;

    /** 标题面包屑 */
    private String headingPath;

    /** 文档类型（CHAPTER_NOTE / EXAM_SUMMARY） */
    private String docType;

    /** 相似度分值（0~1，越大越相关） */
    private Double score;

    /** 切片正文 */
    private String content;

    /** Qdrant 向量点 ID */
    private String vectorId;
}