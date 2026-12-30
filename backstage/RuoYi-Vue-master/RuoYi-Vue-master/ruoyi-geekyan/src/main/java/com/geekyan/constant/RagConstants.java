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

    /** 单片最小字符数，小于该值的切片尝试并入相邻片 */
    public static final int CHUNK_MIN_SEGMENT = 150;

    /** Qdrant 默认 collection 名称 */
    public static final String DEFAULT_COLLECTION = "geekyan_knowledge";

    /** 向量化批大小（单次请求送入模型的切片数） */
    public static final int EMBED_BATCH_SIZE = 10;

    /** 向量化失败最大重试次数 */
    public static final int EMBED_MAX_RETRY = 3;

    /** 作用域：个人资料 */
    public static final int SCOPE_PERSONAL = 1;

    /** 作用域：示范公共资料（所有用户可检索） */
    public static final int SCOPE_PUBLIC = 2;

    /** 文档类型：章节讲解笔记（普通章节文件） */
    public static final String DOC_TYPE_CHAPTER_NOTE = "CHAPTER_NOTE";

    /** 文档类型：考点总结（EX- 前缀目录下的高频考点，AI 对练出题优先检索） */
    public static final String DOC_TYPE_EXAM_SUMMARY = "EXAM_SUMMARY";

    /** 考点总结目录/文件名的前缀标识 */
    public static final String EXAM_SUMMARY_PREFIX = "EX-";

    /** Qdrant payload 中存放切片正文的键名 */
    public static final String PAYLOAD_TEXT_KEY = "text";

    /** 标题层级分隔符（用于 heading_path 面包屑） */
    public static final String HEADING_SEPARATOR = " > ";
}