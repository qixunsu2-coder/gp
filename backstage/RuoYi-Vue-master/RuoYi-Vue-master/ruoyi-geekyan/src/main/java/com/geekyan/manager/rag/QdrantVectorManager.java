package com.geekyan.manager.rag;

import com.geekyan.constant.RagConstants;
import com.geekyan.domain.entity.GyKbChunk;
import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.domain.rag.RetrievedChunk;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * Qdrant 向量库增删改查封装。
 * <p>
 * 关键设计：
 * 1. 写入时由调用方生成 point id（UUID），返回给上层回填 gy_kb_chunk.vector_id，便于对账与删除；
 * 2. 向量化输入前置「文件名 + 标题面包屑」，payload 正文仍存原始切片文本，两者分离；
 * 3. 检索强制带作用域过滤：公共资料(scopeType=2) + 本人资料(scopeType=1 且 userId=自己)，防越权。
 */
@Component
public class QdrantVectorManager {

    private static final Logger log = LoggerFactory.getLogger(QdrantVectorManager.class);

    /** payload 元数据键名 */
    public static final String KEY_DOC_ID = "docId";
    public static final String KEY_CHUNK_ID = "chunkId";
    public static final String KEY_USER_ID = "userId";
    public static final String KEY_SUBJECT_ID = "subjectId";
    public static final String KEY_SCOPE_TYPE = "scopeType";
    public static final String KEY_DOC_TYPE = "docType";
    public static final String KEY_FILE_NAME = "fileName";
    public static final String KEY_HEADING_PATH = "headingPath";

    /** query 术语抽取用的正则：英文/数字 token、非汉字字符 */
    private static final Pattern LATIN_TERM = Pattern.compile("[A-Za-z][A-Za-z0-9/+#.\\-]{1,}");
    private static final Pattern ZH_NON = Pattern.compile("[^\u4e00-\u9fa5]");

    /** 中文停用字：二元组任一字命中即丢弃（与评测脚本 STOP_CHARS 保持一致） */
    private static final String STOP_CHARS = "的了是在和与或及等对为把被这那其之以就都也很更最可需要应能会从到上下中内外前后个条种些么什怎样吗呢吧啊";

    @Autowired
    private EmbeddingStore<TextSegment> embeddingStore;

    @Autowired
    private EmbeddingManager embeddingManager;

    @Value("${geekyan.qdrant.collection:geekyan_knowledge}")
    private String collectionName;

    /** Qdrant REST 端口（用于 payload 补丁，gRPC 侧无对应能力） */
    @Value("${geekyan.qdrant.rest-url:http://127.0.0.1:6333}")
    private String restUrl;

    /** 重排开关：关闭时检索行为与 1316 片基线逐位一致（默认关闭，便于 A/B 复现） */
    @Value("${geekyan.rag.rerank.enabled:false}")
    private boolean rerankEnabled;

    /** 重排候选池：先按该数量多召回，重排后再截断到 topK */
    @Value("${geekyan.rag.rerank.pool-size:15}")
    private int rerankPoolSize;

    /** CHAPTER_NOTE 类型的分数加成（抬严格口径命中） */
    @Value("${geekyan.rag.rerank.doc-type-boost:0.02}")
    private double docTypeBoost;

    /** 混合检索中词法覆盖率（query 术语命中比例）的权重；默认 0 = 关闭该手段（定参实测为负向信号） */
    @Value("${geekyan.rag.rerank.lex-weight:0}")
    private double lexWeight;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * 写入某文档的全部切片向量（调用前请先删除旧向量，避免重复）
     *
     * @return 生成的 point id 列表，顺序与 chunks 一致，供回填 vector_id
     */
    public List<String> upsertDocChunks(GyKbDocument doc, List<GyKbChunk> chunks) {
        List<String> vectorIds = new ArrayList<>();
        if (doc == null || chunks == null || chunks.isEmpty()) {
            return vectorIds;
        }
        List<String> embedTexts = new ArrayList<>(chunks.size());
        List<TextSegment> segments = new ArrayList<>(chunks.size());
        String fileName = doc.getFileName() == null ? "" : doc.getFileName();

        for (GyKbChunk chunk : chunks) {
            String heading = chunk.getHeadingPath() == null ? "" : chunk.getHeadingPath();
            String body = chunk.getContent() == null ? "" : chunk.getContent();
            embedTexts.add(fileName + " " + heading + "\n" + body);

            Metadata metadata = new Metadata();
            if (doc.getDocId() != null) {
                metadata.put(KEY_DOC_ID, doc.getDocId().longValue());
            }
            if (chunk.getChunkId() != null) {
                metadata.put(KEY_CHUNK_ID, chunk.getChunkId().longValue());
            }
            if (doc.getUserId() != null) {
                metadata.put(KEY_USER_ID, doc.getUserId().longValue());
            }
            if (doc.getSubjectId() != null) {
                metadata.put(KEY_SUBJECT_ID, doc.getSubjectId().longValue());
            }
            if (doc.getScopeType() != null) {
                metadata.put(KEY_SCOPE_TYPE, doc.getScopeType().intValue());
            }
            if (doc.getDocType() != null && !doc.getDocType().isEmpty()) {
                metadata.put(KEY_DOC_TYPE, doc.getDocType());
            }
            metadata.put(KEY_FILE_NAME, fileName);
            metadata.put(KEY_HEADING_PATH, heading);
            segments.add(TextSegment.from(body, metadata));
            vectorIds.add(UUID.randomUUID().toString());
        }

        List<Embedding> embeddings = embeddingManager.embedAll(embedTexts);
        if (embeddings.size() != segments.size()) {
            throw new IllegalStateException("向量条数与切片条数不一致：" + embeddings.size()
                    + " vs " + segments.size());
        }
        embeddingStore.addAll(vectorIds, embeddings, segments);
        log.info("文档 {} 写入 Qdrant {} 条向量", doc.getDocId(), vectorIds.size());
        return vectorIds;
    }

    /**
     * 删除指定文档的全部向量
     */
    public void deleteDocVectors(Long docId) {
        if (docId == null) {
            return;
        }
        embeddingStore.removeAll(metadataKey(KEY_DOC_ID).isEqualTo(docId.longValue()));
    }

    /**
     * 按 docId 补写 payload 中的 docType（供历史数据回填，无需重新向量化）。
     * <p>
     * gRPC 客户端未暴露 setPayload，这里走 Qdrant REST 的 points/payload 接口。
     *
     * @return 是否成功
     */
    public boolean patchDocType(Long docId, String docType) {
        if (docId == null || docType == null || docType.trim().isEmpty()) {
            return false;
        }
        String body = "{\"payload\":{\"" + KEY_DOC_TYPE + "\":\"" + docType.trim() + "\"},"
                + "\"filter\":{\"must\":[{\"key\":\"" + KEY_DOC_ID + "\",\"match\":{\"value\":" + docId + "}}]}}";
        String url = restUrl.replaceAll("/+$", "") + "/collections/" + collectionName + "/points/payload?wait=true";
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Qdrant payload 补丁失败(" + response.statusCode() + ")："
                        + response.body());
            }
            return true;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Qdrant payload 补丁失败：" + docId + " - " + ex.getMessage(), ex);
        }
    }

    /**
     * 相似度检索
     *
     * @param userId    当前登录用户（用于放行其个人资料）
     * @param subjectId 限定科目；为空则不限科目
     * @param topK      召回条数
     * @param minScore  相似度阈值
     */
    public List<RetrievedChunk> search(Long userId, Long subjectId, String query, int topK, double minScore) {
        return search(userId, subjectId, null, query, topK, minScore);
    }

    /**
     * 相似度检索（可按文档类型收窄，如 AI 对练出题只取 EXAM_SUMMARY）
     *
     * @param docType 文档类型过滤；为空则不限（CHAPTER_NOTE / EXAM_SUMMARY）
     */
    public List<RetrievedChunk> search(Long userId, Long subjectId, String docType, String query,
            int topK, double minScore) {
        List<RetrievedChunk> result = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) {
            return result;
        }
        int finalTopK = topK > 0 ? topK : RagConstants.RAG_TOP_K;
        int fetchSize = rerankEnabled ? Math.max(finalTopK, rerankPoolSize) : finalTopK;
        Embedding queryEmbedding = embeddingManager.embed(query);
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(fetchSize)
                .minScore(minScore > 0 ? minScore : RagConstants.RAG_SCORE_THRESHOLD)
                .filter(buildScopeFilter(userId, subjectId, docType))
                .build();

        EmbeddingSearchResult<TextSegment> searchResult = embeddingStore.search(request);
        for (EmbeddingMatch<TextSegment> match : searchResult.matches()) {
            result.add(toRetrievedChunk(match));
        }
        if (rerankEnabled && !result.isEmpty()) {
            return rerank(result, query, finalTopK);
        }
        return result;
    }

    /**
     * 重排：分数 + 文档类型加成 + 词法覆盖率，重排后截断到 topK。
     * <p>
     * 与评测脚本 TESTRAG/eval/run_eval_rerank.ps1 的打分口径严格一致，
     * 保证「离线评测得到的增量」与「线上检索行为」可比。
     */
    private List<RetrievedChunk> rerank(List<RetrievedChunk> candidates, String query, int topK) {
        Set<String> terms = extractQueryTerms(query);
        List<RetrievedChunk> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble((RetrievedChunk c) -> rerankScore(c, terms)).reversed());
        return sorted.size() <= topK ? sorted : new ArrayList<>(sorted.subList(0, topK));
    }

    private double rerankScore(RetrievedChunk chunk, Set<String> terms) {
        double score = chunk.getScore() == null ? 0.0 : chunk.getScore();
        if (RagConstants.DOC_TYPE_CHAPTER_NOTE.equals(chunk.getDocType())) {
            score += docTypeBoost;
        }
        return score + lexWeight * lexCoverage(chunk.getContent(), terms);
    }

    /** 词法覆盖率 = query 术语在正文中命中的比例，取值 [0,1] */
    private double lexCoverage(String content, Set<String> terms) {
        if (content == null || content.isEmpty() || terms.isEmpty()) {
            return 0.0;
        }
        String lower = content.toLowerCase();
        int found = 0;
        for (String term : terms) {
            if (lower.contains(term)) {
                found++;
            }
        }
        return (double) found / terms.size();
    }

    /**
     * query 术语抽取：英文/数字 token + 中文二元组（滤掉停用字，避免「的/是/和」等虚词贡献覆盖率）
     */
    private Set<String> extractQueryTerms(String query) {
        Set<String> terms = new HashSet<>();
        if (query == null) {
            return terms;
        }
        Matcher latin = LATIN_TERM.matcher(query);
        while (latin.find()) {
            terms.add(latin.group().toLowerCase());
        }
        String zh = ZH_NON.matcher(query).replaceAll("");
        for (int i = 0; i + 1 < zh.length(); i++) {
            String bigram = zh.substring(i, i + 2);
            if (STOP_CHARS.indexOf(bigram.charAt(0)) >= 0 || STOP_CHARS.indexOf(bigram.charAt(1)) >= 0) {
                continue;
            }
            terms.add(bigram);
        }
        return terms;
    }

    /**
     * 作用域过滤：公共资料 OR 本人资料，并按科目 / 文档类型收窄
     */
    private Filter buildScopeFilter(Long userId, Long subjectId, String docType) {
        long uid = userId == null ? 0L : userId;
        Filter publicScope = metadataKey(KEY_SCOPE_TYPE).isEqualTo(RagConstants.SCOPE_PUBLIC);
        Filter personalScope = metadataKey(KEY_SCOPE_TYPE).isEqualTo(RagConstants.SCOPE_PERSONAL)
                .and(metadataKey(KEY_USER_ID).isEqualTo(uid));
        Filter scopeFilter = publicScope.or(personalScope);

        if (subjectId != null) {
            scopeFilter = metadataKey(KEY_SUBJECT_ID).isEqualTo(subjectId.longValue()).and(scopeFilter);
        }
        if (docType != null && !docType.trim().isEmpty()) {
            scopeFilter = metadataKey(KEY_DOC_TYPE).isEqualTo(docType.trim()).and(scopeFilter);
        }
        return scopeFilter;
    }

    private RetrievedChunk toRetrievedChunk(EmbeddingMatch<TextSegment> match) {
        TextSegment segment = match.embedded();
        Metadata metadata = segment.metadata();
        RetrievedChunk chunk = new RetrievedChunk();
        chunk.setChunkId(metadata.getLong(KEY_CHUNK_ID));
        chunk.setDocId(metadata.getLong(KEY_DOC_ID));
        chunk.setFileName(metadata.getString(KEY_FILE_NAME));
        chunk.setHeadingPath(metadata.getString(KEY_HEADING_PATH));
        chunk.setDocType(metadata.getString(KEY_DOC_TYPE));
        chunk.setScore(match.score());
        chunk.setContent(segment.text());
        chunk.setVectorId(match.embeddingId());
        return chunk;
    }
}