package com.geekyan.controller.admin;

import com.geekyan.constant.RagConstants;
import com.geekyan.domain.entity.GyKbChunk;
import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.domain.rag.RetrievedChunk;
import com.geekyan.domain.vo.KbChatVo;
import com.geekyan.enums.SubjectCodeEnum;
import com.geekyan.manager.lock.RedisLockManager;
import com.geekyan.manager.rag.QdrantVectorManager;
import com.geekyan.service.IGyKbService;
import com.geekyan.service.impl.GyKbServiceImpl;
import com.ruoyi.common.annotation.Anonymous;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 管理后台：知识库管理接口（批量导入、切片查看、检索调试）。
 * <p>
 * 导入与检索接口标 @Anonymous，仅为论文实验期免登录调用；上线前应移除。
 */
@RestController
@RequestMapping("/admin/kb")
public class GyAdminKbController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(GyAdminKbController.class);

    /** 批量导入进度（单机实验用，进程内共享） */
    private static final AtomicInteger IMPORT_TOTAL = new AtomicInteger();
    private static final AtomicInteger IMPORT_DONE = new AtomicInteger();
    private static final AtomicInteger IMPORT_FAILED = new AtomicInteger();
    private static final AtomicReference<String> IMPORT_CURRENT = new AtomicReference<>("");
    private static final AtomicReference<String> IMPORT_LAST_ERROR = new AtomicReference<>("");
    private static volatile boolean importing = false;

    /** 重向量化互斥标志：批量与单篇共用，防止并发重建同一批切片/向量 */
    private static final AtomicBoolean REVECTORIZING = new AtomicBoolean(false);

    /** 重向量化分布式锁：多实例部署时兜底，key 固定 */
    private static final String REV_LOCK_KEY = "geekyan:kb:revectorize:lock";
    /** 锁 TTL：全量 62 篇约 33 分钟，留足余量防任务未完锁先过期 */
    private static final long REV_LOCK_TTL_SECONDS = 7200L;
    /** 本进程当前持有的锁 token（批量任务需在异步线程释放，故用原子引用跨线程传递） */
    private static final AtomicReference<String> REV_LOCK_TOKEN = new AtomicReference<>("");

    /** 批量重向量化进度（异步任务，接口返回 taskId 供轮询） */
    private static final AtomicReference<String> REV_TASK_ID = new AtomicReference<>("");
    private static final AtomicInteger REV_TOTAL = new AtomicInteger();
    private static final AtomicInteger REV_DONE = new AtomicInteger();
    private static final AtomicInteger REV_FAILED = new AtomicInteger();
    private static final AtomicInteger REV_CHUNK_COUNT = new AtomicInteger();
    private static final AtomicReference<String> REV_CURRENT = new AtomicReference<>("");
    private static final AtomicReference<String> REV_LAST_ERROR = new AtomicReference<>("");
    private static volatile long REV_START_MS = 0L;

    @Autowired
    private IGyKbService kbService;

    @Autowired
    private GyKbServiceImpl kbServiceImpl;

    @Autowired
    private QdrantVectorManager qdrantVectorManager;

    @Autowired
    private RedisLockManager redisLockManager;

    @Autowired
    @Qualifier("geekyanExecutor")
    private Executor geekyanExecutor;

    /**
     * 分页查看文档切片（含向量化状态）
     */
    @GetMapping("/chunks")
    public AjaxResult listChunks(Long docId, Integer pageNum, Integer pageSize) {
        List<GyKbChunk> chunks = kbServiceImpl.listChunks(docId);
        return AjaxResult.success(chunks);
    }

    /**
     * 文档列表（含状态、切片数）
     */
    @Anonymous
    @GetMapping("/docs")
    public AjaxResult listDocs(Long subjectId) {
        List<GyKbDocument> docs = kbService.listDocuments(subjectId);
        return AjaxResult.success(docs);
    }

    /**
     * 批量导入本地语料目录（异步执行，进度见 /admin/kb/import-progress）
     *
     * @param dir       语料根目录（如 .../TESTRAG/VesselPaper），其一级子目录名需为 DS/CO/OS/CN
     * @param userId    归属用户ID（实验期固定 1）
     * @param scopeType 作用域：2=公共示范资料
     */
    @Anonymous
    @PostMapping("/import-dir")
    public AjaxResult importDir(String dir, Long userId, Integer scopeType) {
        if (importing) {
            return AjaxResult.error("已有导入任务在执行，请先查询进度");
        }
        if (REVECTORIZING.get()) {
            return AjaxResult.error("重向量化任务正在执行，请先查询进度");
        }
        File root = new File(dir == null ? "" : dir);
        if (!root.isDirectory()) {
            return AjaxResult.error("目录不存在：" + dir);
        }
        final Long ownerId = userId == null ? 1L : userId;
        final int scope = scopeType == null ? 2 : scopeType;

        List<File> files = collectMarkdown(root);
        if (files.isEmpty()) {
            return AjaxResult.error("目录下未找到 .md 文件：" + dir);
        }
        IMPORT_TOTAL.set(files.size());
        IMPORT_DONE.set(0);
        IMPORT_FAILED.set(0);
        IMPORT_LAST_ERROR.set("");
        IMPORT_CURRENT.set("");
        importing = true;

        geekyanExecutor.execute(() -> {
            long start = System.currentTimeMillis();
            for (File file : files) {
                IMPORT_CURRENT.set(file.getName());
                try {
                    Long subjectId = resolveSubjectId(root, file);
                    if (subjectId == null) {
                        throw new IllegalStateException("无法从目录推断科目：" + file.getParent());
                    }
                    String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                    String relativePath = relativePathOf(root, file);
                    kbService.uploadDocument(ownerId, subjectId, file.getName(), text, scope, relativePath);
                } catch (Exception ex) {
                    IMPORT_FAILED.incrementAndGet();
                    IMPORT_LAST_ERROR.set(file.getName() + ": " + ex.getMessage());
                    log.error("导入失败 {}：{}", file.getName(), ex.getMessage());
                } finally {
                    IMPORT_DONE.incrementAndGet();
                }
            }
            importing = false;
            IMPORT_CURRENT.set("");
            log.info("批量导入结束：共 {}，失败 {}，耗时 {} 秒", IMPORT_TOTAL.get(),
                    IMPORT_FAILED.get(), (System.currentTimeMillis() - start) / 1000);
        });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", files.size());
        data.put("status", "started");
        return AjaxResult.success("导入任务已启动", data);
    }

    /**
     * 批量导入进度
     */
    @Anonymous
    @GetMapping("/import-progress")
    public AjaxResult importProgress() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", importing);
        data.put("total", IMPORT_TOTAL.get());
        data.put("done", IMPORT_DONE.get());
        data.put("failed", IMPORT_FAILED.get());
        data.put("current", IMPORT_CURRENT.get());
        data.put("lastError", IMPORT_LAST_ERROR.get());
        return AjaxResult.success(data);
    }

    /**
     * 检索调试接口（论文实验用）：返回命中切片与相似度
     *
     * @param docType 可选，CHAPTER_NOTE / EXAM_SUMMARY，用于验证考点总结优先检索
     */
    @Anonymous
    @GetMapping("/search")
    public AjaxResult search(String query, Long userId, Long subjectId, String docType,
            Integer topK, Double minScore) {
        long start = System.currentTimeMillis();
        List<RetrievedChunk> chunks = qdrantVectorManager.search(
                userId == null ? 1L : userId,
                subjectId,
                docType,
                query,
                topK == null ? 0 : topK,
                minScore == null ? 0 : minScore);

        List<Map<String, Object>> hits = new ArrayList<>(chunks.size());
        for (RetrievedChunk chunk : chunks) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("score", Math.round(chunk.getScore() * 10000) / 10000.0);
            item.put("docId", chunk.getDocId());
            item.put("chunkId", chunk.getChunkId());
            item.put("fileName", chunk.getFileName());
            item.put("headingPath", chunk.getHeadingPath());
            item.put("docType", chunk.getDocType());
            item.put("vectorId", chunk.getVectorId());
            item.put("content", chunk.getContent());
            hits.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", query);
        data.put("docType", docType);
        data.put("count", hits.size());
        data.put("costMs", System.currentTimeMillis() - start);
        data.put("hits", hits);
        return AjaxResult.success(data);
    }

    /**
     * 知识库问答（论文实验用）：检索 Top-K -> 拼 Prompt -> 生成答案 -> 回填出处。
     * <p>
     * 返回 data.answer / data.references（每条含 fileName、headingPath、score）/ data.costMs。
     */
    @Anonymous
    @PostMapping("/chat")
    public AjaxResult chat(String question, Long userId, Long subjectId) {
        if (question == null || question.trim().isEmpty()) {
            return AjaxResult.error("question 不能为空");
        }
        try {
            KbChatVo vo = kbService.chat(userId == null ? 1L : userId, subjectId, question);
            return AjaxResult.success(vo);
        } catch (Exception ex) {
            log.error("知识库问答失败：{}", ex.getMessage(), ex);
            return AjaxResult.error("知识库问答失败：" + ex.getMessage());
        }
    }

    /**
     * 对指定文档重新切片并向量化（原地重建，不删除文档记录本身）
     * <p>
     * 单篇耗时通常在数秒到数分钟，保持同步返回；但仍需抢锁，
     * 因为它与批量任务都会"先删后建"，并发执行会交叉删除对方的切片。
     */
    @PostMapping("/revectorize/{docId}")
    public AjaxResult revectorize(@PathVariable Long docId) {
        if (importing) {
            return AjaxResult.error("批量导入正在执行，请稍后再重向量化");
        }
        final String token = UUID.randomUUID().toString();
        try {
            if (!acquireRevectorizeLock(token)) {
                return AjaxResult.error("已有重向量化任务在执行，请稍后再试");
            }
        } catch (IllegalStateException ex) {
            return AjaxResult.error(ex.getMessage());
        }
        try {
            int count = kbService.reVectorize(docId);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("docId", docId);
            data.put("chunkCount", count);
            return AjaxResult.success("已重新向量化", data);
        } catch (Exception ex) {
            log.error("重新向量化失败 {}：{}", docId, ex.getMessage(), ex);
            return AjaxResult.error("重新向量化失败：" + ex.getMessage());
        } finally {
            releaseRevectorizeLock(token);
        }
    }

    /**
     * 批量重新切片并向量化（异步执行，立即返回 taskId，进度见 /admin/kb/revectorize-progress）
     * <p>
     * 全量 62 篇约 33 分钟，同步返回会让 HTTP 连接长时间挂住，
     * 因此改为后台线程执行，接口只负责抢锁、初始化进度、派发任务。
     *
     * @param subjectId 可选，限定科目
     */
    @PostMapping("/revectorize-all")
    public AjaxResult revectorizeAll(Long subjectId) {
        if (importing) {
            return AjaxResult.error("批量导入正在执行，请稍后再重向量化");
        }
        final String token = UUID.randomUUID().toString();
        try {
            if (!acquireRevectorizeLock(token)) {
                return AjaxResult.error("已有重向量化任务在执行，请稍后再试");
            }
        } catch (IllegalStateException ex) {
            return AjaxResult.error(ex.getMessage());
        }

        final String taskId = "rev-" + System.currentTimeMillis();
        final List<GyKbDocument> docs;
        try {
            docs = kbService.listDocuments(subjectId);
        } catch (Exception ex) {
            releaseRevectorizeLock(token);
            return AjaxResult.error("查询文档列表失败：" + ex.getMessage());
        }

        REV_TASK_ID.set(taskId);
        REV_TOTAL.set(docs.size());
        REV_DONE.set(0);
        REV_FAILED.set(0);
        REV_CHUNK_COUNT.set(0);
        REV_CURRENT.set("");
        REV_LAST_ERROR.set("");
        REV_START_MS = System.currentTimeMillis();

        geekyanExecutor.execute(() -> {
            try {
                for (GyKbDocument doc : docs) {
                    REV_CURRENT.set(doc.getFileName());
                    try {
                        REV_CHUNK_COUNT.addAndGet(kbService.reVectorize(doc.getDocId()));
                    } catch (Exception ex) {
                        REV_FAILED.incrementAndGet();
                        REV_LAST_ERROR.set(doc.getFileName() + ": " + ex.getMessage());
                        log.error("批量重向量化失败 docId={}：{}", doc.getDocId(), ex.getMessage(), ex);
                    } finally {
                        REV_DONE.incrementAndGet();
                    }
                }
                log.info("批量重向量化结束：共 {}，失败 {}，切片 {}，耗时 {} 秒", REV_TOTAL.get(),
                        REV_FAILED.get(), REV_CHUNK_COUNT.get(),
                        (System.currentTimeMillis() - REV_START_MS) / 1000);
            } finally {
                REV_CURRENT.set("");
                releaseRevectorizeLock(token);
            }
        });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", taskId);
        data.put("total", docs.size());
        data.put("status", "started");
        return AjaxResult.success("重向量化任务已启动", data);
    }

    /**
     * 批量重向量化进度
     *
     * @param taskId 可选，传入时校验是否为当前任务；不传则返回最近一次任务
     */
    @GetMapping("/revectorize-progress")
    public AjaxResult revectorizeProgress(String taskId) {
        String currentTaskId = REV_TASK_ID.get();
        if (taskId != null && !taskId.isEmpty() && !taskId.equals(currentTaskId)) {
            return AjaxResult.error("任务不存在或已被覆盖：" + taskId);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", REVECTORIZING.get());
        data.put("taskId", currentTaskId);
        data.put("total", REV_TOTAL.get());
        data.put("done", REV_DONE.get());
        data.put("failed", REV_FAILED.get());
        data.put("chunkCount", REV_CHUNK_COUNT.get());
        data.put("current", REV_CURRENT.get());
        data.put("lastError", REV_LAST_ERROR.get());
        data.put("costMs", REV_START_MS > 0 ? System.currentTimeMillis() - REV_START_MS : 0);
        return AjaxResult.success(data);
    }

    /**
     * 抢重向量化锁：进程内标志 + Redis 分布式锁双层。
     * <p>
     * 进程内标志拦住同实例的重复点击（不依赖网络），Redis 锁拦住跨实例并发。
     * 两者都抢到才算成功；任一失败都要回滚已抢到的部分，避免留下"空占位"。
     */
    private boolean acquireRevectorizeLock(String token) {
        if (!REVECTORIZING.compareAndSet(false, true)) {
            return false;
        }
        try {
            if (!redisLockManager.tryLock(REV_LOCK_KEY, token, REV_LOCK_TTL_SECONDS)) {
                REVECTORIZING.set(false);
                return false;
            }
        } catch (Exception ex) {
            REVECTORIZING.set(false);
            log.error("获取重向量化分布式锁失败：{}", ex.getMessage());
            throw new IllegalStateException("重向量化锁不可用，请检查 Redis：" + ex.getMessage());
        }
        REV_LOCK_TOKEN.set(token);
        return true;
    }

    /**
     * 释放重向量化锁：Redis 删除失败也要清掉进程内标志，否则本实例会被永久卡死。
     */
    private void releaseRevectorizeLock(String token) {
        try {
            redisLockManager.unlock(REV_LOCK_KEY, token);
        } catch (Exception ex) {
            log.error("释放重向量化分布式锁失败：{}", ex.getMessage());
        } finally {
            if (token.equals(REV_LOCK_TOKEN.get())) {
                REV_LOCK_TOKEN.set("");
            }
            REVECTORIZING.set(false);
        }
    }

    /**
     * 回填 Qdrant payload 中的 docType（按 MySQL 现有 doc_type 逐文档补丁，无需重新向量化）
     */
    @Anonymous
    @PostMapping("/backfill-doc-type")
    public AjaxResult backfillDocType() {
        List<GyKbDocument> docs = kbService.listDocuments(null);
        int patched = 0;
        int failed = 0;
        for (GyKbDocument doc : docs) {
            String docType = doc.getDocType() == null || doc.getDocType().isEmpty()
                    ? RagConstants.DOC_TYPE_CHAPTER_NOTE
                    : doc.getDocType();
            try {
                if (qdrantVectorManager.patchDocType(doc.getDocId(), docType)) {
                    patched++;
                }
            } catch (Exception ex) {
                failed++;
                log.error("payload 回填失败 docId={}：{}", doc.getDocId(), ex.getMessage());
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", docs.size());
        data.put("patched", patched);
        data.put("failed", failed);
        return AjaxResult.success(data);
    }

    private List<File> collectMarkdown(File root) {
        List<File> files = new ArrayList<>();
        File[] children = root.listFiles();
        if (children == null) {
            return files;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                files.addAll(collectMarkdown(child));
            } else if (child.getName().toLowerCase().endsWith(".md")) {
                files.add(child);
            }
        }
        return files;
    }

    /**
     * 从「语料根目录 -> 文件」的路径中找第一个匹配科目编码的目录名。
     * 注意 root 自身名字也算一段：支持直接传 .../VesselPaper/CN 这种子目录。
     */
    private Long resolveSubjectId(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        String relative = filePath.startsWith(rootPath)
                ? root.getName() + filePath.substring(rootPath.length())
                : filePath;
        for (String segment : relative.split("\\\\|/")) {
            Long subjectId = SubjectCodeEnum.resolveSubjectId(segment);
            if (subjectId != null) {
                return subjectId;
            }
        }
        return null;
    }

    /**
     * 计算文件相对语料根目录的路径（统一为正斜杠），供 EX- 前缀识别与溯源展示
     */
    private String relativePathOf(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        String relative = filePath.startsWith(rootPath)
                ? filePath.substring(rootPath.length())
                : filePath;
        return relative.replace('\\', '/').replaceAll("^/+", "");
    }
}