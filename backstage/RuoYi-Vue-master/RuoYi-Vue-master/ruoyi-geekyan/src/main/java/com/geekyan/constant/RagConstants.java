package com.geekyan.constant;

/**
 * RAG 检索相关常量
 */
public final class RagConstants {

    private RagConstants() {
    }

    /** 默认召回条数 Top-K */
    public static final int RAG_TOP_K = 5;

    /** 相似度阈值（低于该分值的召回结果丢弃） */
    public static final double RAG_SCORE_THRESHOLD = 0.6;

    /** 切片最大字符数 */
    public static final int CHUNK_MAX_SEGMENT = 800;

    /** 相邻切片重叠字符数 */
    public static final int CHUNK_OVERLAP_SIZE = 100;

    /** Qdrant 默认 collection 名称 */
    public static final String DEFAULT_COLLECTION = "geekyan_knowledge";
}
