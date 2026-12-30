package com.geekyan.controller.app;

import com.geekyan.constant.RagConstants;
import com.geekyan.domain.entity.GyKbChunk;
import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.domain.rag.RetrievedChunk;
import com.geekyan.enums.SubjectCodeEnum;
import com.geekyan.manager.rag.QdrantVectorManager;
import com.geekyan.service.IGyKbService;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * C端：知识库接口（科目资料列表、文档上传、处理进度查询、检索调试）。
 * <p>
 * 上传与删除均按当前登录用户归属：个人资料（scopeType=1）仅本人可见可删，
 * 公共示范资料（scopeType=2）所有用户可检索。
 */
@RestController
@RequestMapping("/app/kb")
public class GyKbController {

    private static final Logger log = LoggerFactory.getLogger(GyKbController.class);

    @Autowired
    private IGyKbService kbService;

    @Autowired
    private QdrantVectorManager qdrantVectorManager;

    /**
     * 文档列表（我的资料 + 公共资料，含解析状态与切片数）
     *
     * @param subjectId 限定科目，可为空
     * @param scopeType 1=个人 2=公共，可为空（为空则两类都返回）
     */
    @GetMapping("/docs")
    public AjaxResult listDocs(Long subjectId, Integer scopeType) {
        Long userId = currentUserId();
        List<GyKbDocument> docs = scopeType == null
                ? kbService.listDocumentsByUser(userId, subjectId, null)
                : kbService.listDocumentsByUser(userId, subjectId, scopeType);
        List<Map<String, Object>> items = new ArrayList<>(docs.size());
        for (GyKbDocument doc : docs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("docId", doc.getDocId());
            item.put("fileName", doc.getFileName());
            item.put("subjectId", doc.getSubjectId());
            item.put("subjectCode", SubjectCodeEnum.codeOf(doc.getSubjectId()));
            item.put("docType", doc.getDocType());
            item.put("scopeType", doc.getScopeType());
            item.put("embedStatus", doc.getEmbedStatus());
            item.put("chunkCount", doc.getChunkCount());
            item.put("errorMsg", doc.getErrorMsg());
            item.put("createTime", doc.getCreateTime());
            items.add(item);
        }
        return AjaxResult.success(items);
    }

    /**
     * 上传文档（.md / .txt），同步完成切分与向量化，返回文档ID与切片数
     *
     * @param file        文档文件
     * @param subjectId   科目ID（与 subjectCode 二选一）
     * @param subjectCode 科目编码 DS/CO/OS/CN（与 subjectId 二选一）
     * @param scopeType   1=个人（默认） 2=公共示范
     */
    @PostMapping("/upload")
    public AjaxResult upload(MultipartFile file, Long subjectId, String subjectCode, Integer scopeType) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("文件不能为空");
        }
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.trim().isEmpty()) {
            return AjaxResult.error("文件名不能为空");
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".md") && !lower.endsWith(".txt")) {
            return AjaxResult.error("仅支持 .md / .txt 文档");
        }
        Long resolvedSubjectId = subjectId != null ? subjectId : SubjectCodeEnum.resolveSubjectId(subjectCode);
        if (resolvedSubjectId == null) {
            return AjaxResult.error("请指定科目：subjectId 或 subjectCode(DS/CO/OS/CN)");
        }
        Long userId = currentUserId();
        int scope = scopeType == null ? RagConstants.SCOPE_PERSONAL : scopeType;
        try {
            String text = new String(file.getBytes(), StandardCharsets.UTF_8);
            Long docId = kbService.uploadDocument(userId, resolvedSubjectId, fileName, text, scope);
            GyKbDocument doc = findDoc(userId, docId);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("docId", docId);
            data.put("fileName", fileName);
            data.put("docType", doc == null ? null : doc.getDocType());
            data.put("embedStatus", doc == null ? null : doc.getEmbedStatus());
            data.put("chunkCount", doc == null ? null : doc.getChunkCount());
            return AjaxResult.success("上传成功", data);
        } catch (Exception ex) {
            log.error("文档上传失败 {}：{}", fileName, ex.getMessage(), ex);
            return AjaxResult.error("文档上传失败：" + ex.getMessage());
        }
    }

    /**
     * 删除文档（含切片与向量），仅允许删除本人上传的资料
     */
    @DeleteMapping("/docs/{docId}")
    public AjaxResult deleteDoc(@PathVariable Long docId) {
        Long userId = currentUserId();
        try {
            kbService.deleteDocument(docId, userId);
            return AjaxResult.success("已删除");
        } catch (Exception ex) {
            log.error("文档删除失败 {}：{}", docId, ex.getMessage(), ex);
            return AjaxResult.error("文档删除失败：" + ex.getMessage());
        }
    }

    /**
     * 文档切片预览（含标题面包屑与向量ID，便于核对解析质量）
     */
    @GetMapping("/docs/{docId}/chunks")
    public AjaxResult listChunks(@PathVariable Long docId) {
        List<GyKbChunk> chunks = kbService.listChunks(docId);
        List<Map<String, Object>> items = new ArrayList<>(chunks.size());
        for (GyKbChunk chunk : chunks) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("chunkId", chunk.getChunkId());
            item.put("chunkIndex", chunk.getChunkIndex());
            item.put("headingPath", chunk.getHeadingPath());
            item.put("charLength", chunk.getCharLength());
            item.put("vectorId", chunk.getVectorId());
            item.put("content", chunk.getContent());
            items.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("docId", docId);
        data.put("count", items.size());
        data.put("chunks", items);
        return AjaxResult.success(data);
    }

    /**
     * 检索调试（C端联调用）：返回命中切片与相似度
     *
     * @param docType 可选，CHAPTER_NOTE / EXAM_SUMMARY
     */
    @GetMapping("/search")
    public AjaxResult search(String query, Long subjectId, String docType, Integer topK, Double minScore) {
        if (query == null || query.trim().isEmpty()) {
            return AjaxResult.error("query 不能为空");
        }
        long start = System.currentTimeMillis();
        List<RetrievedChunk> chunks = qdrantVectorManager.search(
                currentUserId(), subjectId, docType, query,
                topK == null ? 0 : topK, minScore == null ? 0 : minScore);
        List<Map<String, Object>> hits = new ArrayList<>(chunks.size());
        for (RetrievedChunk chunk : chunks) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("score", Math.round(chunk.getScore() * 10000) / 10000.0);
            item.put("docId", chunk.getDocId());
            item.put("chunkId", chunk.getChunkId());
            item.put("fileName", chunk.getFileName());
            item.put("headingPath", chunk.getHeadingPath());
            item.put("docType", chunk.getDocType());
            item.put("content", chunk.getContent());
            hits.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", query);
        data.put("count", hits.size());
        data.put("costMs", System.currentTimeMillis() - start);
        data.put("hits", hits);
        return AjaxResult.success(data);
    }

    /**
     * 当前登录用户ID；未登录或登录态失效时直接拒绝，避免匿名请求越权访问他人资料
     */
    private Long currentUserId() {
        Long userId = SecurityUtils.getUserId();
        if (userId == null) {
            throw new ServiceException("登录状态已失效，请重新登录");
        }
        return userId;
    }

    /**
     * 按 docId 回查文档（用于回传 docType / chunkCount 等处理结果）
     */
    private GyKbDocument findDoc(Long userId, Long docId) {
        List<GyKbDocument> docs = kbService.listDocumentsByUser(userId, null, null);
        for (GyKbDocument doc : docs) {
            if (doc.getDocId().equals(docId)) {
                return doc;
            }
        }
        return null;
    }
}