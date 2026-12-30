package com.geekyan.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.geekyan.constant.RagConstants;
import com.geekyan.domain.entity.GyKbChunk;
import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.domain.rag.RetrievedChunk;
import com.geekyan.domain.rag.TextChunk;
import com.geekyan.domain.vo.KbChatVo;
import com.geekyan.enums.DocStatusEnum;
import com.geekyan.manager.rag.DocSplitManager;
import com.geekyan.manager.rag.QdrantVectorManager;
import com.geekyan.mapper.GyKbChunkMapper;
import com.geekyan.mapper.GyKbDocumentMapper;
import com.geekyan.service.IGyKbService;
import com.geekyan.util.MarkdownCleanUtil;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 知识库业务实现：文档清洗 -> 幂等判重 -> 切分 -> 向量化 -> 状态机流转。
 * <p>
 * 状态流转（DocStatusEnum）：UPLOADED(0) -> PARSING(1) -> VECTORING(2) -> READY(3)，异常置 FAILED(4)。
 * 幂等：以 (user_id, content_hash) 唯一键判重，重复导入直接跳过，不重复写向量。
 */
@Service
public class GyKbServiceImpl implements IGyKbService {

    private static final Logger log = LoggerFactory.getLogger(GyKbServiceImpl.class);

    /** 检索为空或片段不足以作答时的固定回答（不调用模型，保证可判定） */
    private static final String NO_ANSWER_TEXT = "根据现有知识库资料，无法回答该问题。";

    /**
     * 问答系统提示词：把「只依据片段作答」「出处逐字复制」「超纲题明确拒答」写成硬约束。
     * 用字符串拼接而非文本块，兼容 Java 11 编译级别。
     */
    private static final String KB_SYSTEM_PROMPT = String.join("\n",
            "你是极研AI学习助手，负责基于给定资料片段回答专业课问题。",
            "必须严格遵守以下规则：",
            "1. 只依据【资料片段】中的内容作答，不得使用片段之外的知识，不得编造事实、不得扩写。",
            "2. 若资料片段不足以回答问题，直接输出：" + NO_ANSWER_TEXT + "，不要猜测、不要给出片段之外的内容。",
            "3. 引用出处时，只能逐字复制片段中给出的「文件」与「出处」字段，不得改写、不得合并、不得新增出处。",
            "4. 回答使用简洁中文，可分点说明；可在句末标注依据的片段编号（如 [片段1]）。");

    @Autowired
    private GyKbDocumentMapper documentMapper;

    @Autowired
    private GyKbChunkMapper chunkMapper;

    @Autowired
    private DocSplitManager docSplitManager;

    @Autowired
    private QdrantVectorManager qdrantVectorManager;

    @Autowired
    private ChatModel chatModel;

    @Override
    public void uploadDocument(Long userId, Long subjectId, String fileName, String text) {
        uploadDocument(userId, subjectId, fileName, text, RagConstants.SCOPE_PERSONAL);
    }

    @Override
    public Long uploadDocument(Long userId, Long subjectId, String fileName, String text, Integer scopeType) {
        return uploadDocument(userId, subjectId, fileName, text, scopeType, null);
    }

    /**
     * 带作用域 + 相对路径的上传入口：公共示范资料（scopeType=2）与个人资料（scopeType=1）共用同一套流水线。
     * <p>
     * docType 由 relativePath / fileName 中的 EX- 前缀自动识别：命中即考点总结（EXAM_SUMMARY），
     * 否则为章节讲解（CHAPTER_NOTE），供 AI 对练出题时优先检索考点总结。
     *
     * @return 文档ID；若命中幂等（内容重复）则返回已存在文档的ID
     */
    @Override
    public Long uploadDocument(Long userId, Long subjectId, String fileName, String text,
            Integer scopeType, String relativePath) {
        if (userId == null || subjectId == null) {
            throw new IllegalArgumentException("userId / subjectId 不能为空");
        }
        String cleaned = MarkdownCleanUtil.clean(text);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("文档内容为空：" + fileName);
        }
        String hash = sha256(cleaned);
        String docType = resolveDocType(relativePath, fileName);

        GyKbDocument existed = findExisting(userId, hash);
        if (existed != null) {
            if (Integer.parseInt(DocStatusEnum.FAILED.getCode()) == existed.getEmbedStatus()) {
                log.info("文档上次处理失败，重试导入：{} (docId={})", fileName, existed.getDocId());
                chunkMapper.delete(Wrappers.<GyKbChunk>lambdaQuery().eq(GyKbChunk::getDocId, existed.getDocId()));
                qdrantVectorManager.deleteDocVectors(existed.getDocId());
                existed.setSubjectId(subjectId);
                existed.setScopeType(scopeType == null ? RagConstants.SCOPE_PERSONAL : scopeType);
                existed.setFileName(fileName);
                existed.setDocType(docType);
                if (relativePath != null) {
                    existed.setRelativePath(relativePath);
                }
                existed.setRawContent(cleaned);
                existed.setUpdateTime(new Date());
                documentMapper.updateById(existed);
                runPipeline(existed, cleaned, fileName);
                return existed.getDocId();
            }
            log.info("文档已存在，跳过导入：{} (docId={}, status={})", fileName,
                    existed.getDocId(), existed.getEmbedStatus());
            return existed.getDocId();
        }

        GyKbDocument doc = new GyKbDocument();
        doc.setUserId(userId);
        doc.setSubjectId(subjectId);
        doc.setScopeType(scopeType == null ? RagConstants.SCOPE_PERSONAL : scopeType);
        doc.setFileName(fileName);
        doc.setRelativePath(relativePath);
        doc.setFileType("MD");
        doc.setDocType(docType);
        doc.setSourceType(1);
        doc.setRawContent(cleaned);
        doc.setContentHash(hash);
        doc.setChunkSize(RagConstants.CHUNK_MAX_SEGMENT);
        doc.setChunkOverlap(RagConstants.CHUNK_OVERLAP_SIZE);
        doc.setChunkCount(0);
        doc.setEmbedStatus(Integer.parseInt(DocStatusEnum.UPLOADED.getCode()));
        doc.setCreateTime(new Date());
        doc.setUpdateTime(new Date());
        documentMapper.insert(doc);
        runPipeline(doc, cleaned, fileName);
        return doc.getDocId();
    }

    /**
     * 切分 -> 落切片 -> 向量化 -> 状态流转，供首次导入、失败重试与重向量化共用
     *
     * @return 本次生成的切片数
     */
    private int runPipeline(GyKbDocument doc, String cleaned, String fileName) {
        Long docId = doc.getDocId();
        Long userId = doc.getUserId();
        Long subjectId = doc.getSubjectId();
        try {
            updateStatus(docId, DocStatusEnum.PARSING, null);

            String prefix = fileName == null ? "" : stripExtension(fileName);
            List<TextChunk> textChunks = docSplitManager.splitMarkdown(cleaned,
                    RagConstants.CHUNK_MAX_SEGMENT, RagConstants.CHUNK_OVERLAP_SIZE, prefix);
            if (textChunks.isEmpty()) {
                throw new IllegalStateException("切分结果为空：" + fileName);
            }

            List<GyKbChunk> chunks = new ArrayList<>(textChunks.size());
            for (TextChunk textChunk : textChunks) {
                GyKbChunk chunk = new GyKbChunk();
                chunk.setDocId(docId);
                chunk.setUserId(userId);
                chunk.setSubjectId(subjectId);
                chunk.setChunkIndex(textChunk.getIndex());
                chunk.setHeadingPath(textChunk.getHeadingPath());
                chunk.setContent(textChunk.getContent());
                chunk.setCharLength(textChunk.getCharLength());
                chunk.setCreateTime(new Date());
                chunkMapper.insert(chunk);
                chunks.add(chunk);
            }
            log.info("文档 {} 切分完成：{} 片", fileName, chunks.size());

            updateStatus(docId, DocStatusEnum.VECTORING, null);
            List<String> vectorIds = qdrantVectorManager.upsertDocChunks(doc, chunks);
            for (int i = 0; i < chunks.size(); i++) {
                GyKbChunk chunk = chunks.get(i);
                chunk.setVectorId(vectorIds.get(i));
                chunkMapper.updateById(chunk);
            }

            doc.setChunkCount(chunks.size());
            doc.setUpdateTime(new Date());
            documentMapper.updateById(doc);
            updateStatus(docId, DocStatusEnum.READY, null);
            log.info("文档 {} 入库完成：{} 片已向量化", fileName, chunks.size());
            return chunks.size();
        } catch (Exception ex) {
            log.error("文档 {} 处理失败：{}", fileName, ex.getMessage(), ex);
            updateStatus(docId, DocStatusEnum.FAILED, truncate(ex.getMessage(), 480));
            throw new IllegalStateException("文档处理失败：" + fileName + " - " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<GyKbDocument> listDocuments(Long subjectId) {
        return documentMapper.selectList(Wrappers.<GyKbDocument>lambdaQuery()
                .eq(subjectId != null, GyKbDocument::getSubjectId, subjectId)
                .orderByDesc(GyKbDocument::getDocId));
    }

    @Override
    public List<GyKbDocument> listDocumentsByUser(Long userId, Long subjectId, Integer scopeType) {
        return documentMapper.selectList(Wrappers.<GyKbDocument>lambdaQuery()
                .eq(userId != null, GyKbDocument::getUserId, userId)
                .eq(subjectId != null, GyKbDocument::getSubjectId, subjectId)
                .eq(scopeType != null, GyKbDocument::getScopeType, scopeType)
                .orderByDesc(GyKbDocument::getDocId));
    }

    @Override
    public void deleteDocument(Long docId) {
        if (docId == null) {
            return;
        }
        qdrantVectorManager.deleteDocVectors(docId);
        chunkMapper.delete(Wrappers.<GyKbChunk>lambdaQuery().eq(GyKbChunk::getDocId, docId));
        documentMapper.deleteById(docId);
        log.info("文档 {} 及其切片、向量已删除", docId);
    }

    /**
     * 删除文档并校验归属：非本人文档拒绝删除，避免 C 端误删他人/公共资料
     */
    @Override
    public void deleteDocument(Long docId, Long userId) {
        if (docId == null) {
            return;
        }
        if (userId != null) {
            GyKbDocument doc = documentMapper.selectById(docId);
            if (doc == null) {
                throw new IllegalArgumentException("文档不存在：" + docId);
            }
            if (!userId.equals(doc.getUserId())) {
                throw new IllegalArgumentException("无权删除该文档：" + docId);
            }
        }
        deleteDocument(docId);
    }

    /**
     * 查询切片（供管理端查看与评测核对）
     */
    @Override
    public List<GyKbChunk> listChunks(Long docId) {
        if (docId == null) {
            return Collections.emptyList();
        }
        return chunkMapper.selectList(Wrappers.<GyKbChunk>lambdaQuery()
                .eq(GyKbChunk::getDocId, docId)
                .orderByAsc(GyKbChunk::getChunkIndex));
    }

    /**
     * 原地重新向量化：保留文档记录（relativePath / sourceType / contentHash 等均不丢），
     * 仅删除旧切片与旧向量后按当前原文重新切分、重建向量。
     */
    @Override
    public int reVectorize(Long docId) {
        if (docId == null) {
            throw new IllegalArgumentException("docId 不能为空");
        }
        GyKbDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            throw new IllegalArgumentException("文档不存在：" + docId);
        }
        String raw = doc.getRawContent();
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalStateException("文档原文为空，无法重切：" + docId);
        }
        doc.setDocType(resolveDocType(doc.getRelativePath(), doc.getFileName()));
        documentMapper.updateById(doc);

        qdrantVectorManager.deleteDocVectors(docId);
        chunkMapper.delete(Wrappers.<GyKbChunk>lambdaQuery().eq(GyKbChunk::getDocId, docId));

        int count = runPipeline(doc, raw, doc.getFileName());
        log.info("文档 {} 重新向量化完成：{} 片", docId, count);
        return count;
    }

    /**
     * 知识库问答：检索 Top-K -> 拼 Prompt -> 生成 -> 回填出处。
     * <p>
     * 引用列表直接复用检索结果（不解析模型输出），保证 headingPath 与检索命中逐字一致；
     * 检索为空时短路返回固定「无法回答」，不产生无依据的生成。
     */
    @Override
    public KbChatVo chat(Long userId, Long subjectId, String question) {
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("question 不能为空");
        }
        long start = System.currentTimeMillis();
        Long ownerId = userId == null ? 1L : userId;
        List<RetrievedChunk> chunks = qdrantVectorManager.search(ownerId, subjectId, question,
                RagConstants.RAG_TOP_K, RagConstants.RAG_SCORE_THRESHOLD);

        KbChatVo vo = new KbChatVo();
        vo.setReferences(chunks);
        vo.setRetrievedCount(chunks.size());

        if (chunks.isEmpty()) {
            vo.setAnswer(NO_ANSWER_TEXT);
        } else {
            String answer = chatModel.chat(Arrays.asList(
                    SystemMessage.from(KB_SYSTEM_PROMPT),
                    UserMessage.from(buildPrompt(question, chunks)))).aiMessage().text();
            vo.setAnswer(answer == null ? "" : answer.trim());
        }
        vo.setCostMs(System.currentTimeMillis() - start);
        log.info("知识库问答：subjectId={} 命中={} 耗时={}ms", subjectId, chunks.size(), vo.getCostMs());
        return vo;
    }

    /**
     * 拼装用户侧提示词：每个片段都带「文件 / 出处 / 相似度」，模型只能原样引用出处
     */
    private String buildPrompt(String question, List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("【资料片段】\n");
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk chunk = chunks.get(i);
            double score = chunk.getScore() == null ? 0.0 : chunk.getScore();
            sb.append("片段").append(i + 1).append("：")
                    .append("文件=").append(nullToEmpty(chunk.getFileName()))
                    .append(" ｜ 出处=").append(nullToEmpty(chunk.getHeadingPath()))
                    .append(" ｜ 相似度=").append(String.format(Locale.ROOT, "%.4f", score))
                    .append('\n')
                    .append(nullToEmpty(chunk.getContent()))
                    .append("\n\n");
        }
        sb.append("【问题】\n").append(question.trim()).append("\n\n");
        sb.append("请只依据以上片段作答；若片段不足以回答，请按要求直接输出「")
                .append(NO_ANSWER_TEXT).append("」。");
        return sb.toString();
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private GyKbDocument findExisting(Long userId, String hash) {
        List<GyKbDocument> list = documentMapper.selectList(Wrappers.<GyKbDocument>lambdaQuery()
                .eq(GyKbDocument::getUserId, userId)
                .eq(GyKbDocument::getContentHash, hash)
                .last("limit 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private void updateStatus(Long docId, DocStatusEnum status, String errorMsg) {
        GyKbDocument update = new GyKbDocument();
        update.setDocId(docId);
        update.setEmbedStatus(Integer.parseInt(status.getCode()));
        update.setErrorMsg(errorMsg);
        update.setUpdateTime(new Date());
        documentMapper.updateById(update);
    }

    private String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    /**
     * 识别文档类型：相对路径或文件名中任一段以 EX- 开头即视为考点总结，否则为章节讲解。
     * <p>
     * 例：VesselPaper/CN/EX-高频考点/xxx.md、EX-网络体系结构.md 均识别为 EXAM_SUMMARY。
     */
    private String resolveDocType(String relativePath, String fileName) {
        String source = (relativePath == null ? "" : relativePath) + "/" + (fileName == null ? "" : fileName);
        for (String segment : source.split("\\\\|/")) {
            String normalized = segment.trim().toUpperCase(Locale.ROOT);
            if (!normalized.isEmpty() && normalized.startsWith(RagConstants.EXAM_SUMMARY_PREFIX)) {
                return RagConstants.DOC_TYPE_EXAM_SUMMARY;
            }
        }
        return RagConstants.DOC_TYPE_CHAPTER_NOTE;
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("计算内容指纹失败", ex);
        }
    }
}