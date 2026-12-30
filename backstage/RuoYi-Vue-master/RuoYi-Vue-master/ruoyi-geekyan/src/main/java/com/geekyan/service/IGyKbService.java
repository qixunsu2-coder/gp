package com.geekyan.service;

import java.util.List;

import com.geekyan.domain.entity.GyKbChunk;
import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.domain.vo.KbChatVo;

/**
 * 知识库业务接口：文档上传解析、切片向量化、状态管理。
 */
public interface IGyKbService {

    /**
     * 上传并异步解析文档（切分 -> 向量化 -> 状态流转）
     */
    void uploadDocument(Long userId, Long subjectId, String fileName, String text);

    /**
     * 带作用域的上传入口（scopeType 见 RagConstants.SCOPE_PERSONAL / SCOPE_PUBLIC）
     *
     * @return 文档ID；内容重复命中幂等时返回已存在文档ID
     */
    Long uploadDocument(Long userId, Long subjectId, String fileName, String text, Integer scopeType);

    /**
     * 带作用域 + 相对路径的上传入口：relativePath 中任一段以 EX- 开头则自动识别为考点总结
     *
     * @return 文档ID；内容重复命中幂等时返回已存在文档ID
     */
    Long uploadDocument(Long userId, Long subjectId, String fileName, String text,
            Integer scopeType, String relativePath);

    /**
     * 查询科目下文档列表
     */
    List<GyKbDocument> listDocuments(Long subjectId);

    /**
     * 按归属用户 + 作用域查询文档列表（C端「我的资料」用）
     *
     * @param userId    归属用户；为空表示不限
     * @param subjectId 限定科目；为空表示不限
     * @param scopeType 作用域 1=个人 2=公共；为空表示不限
     */
    List<GyKbDocument> listDocumentsByUser(Long userId, Long subjectId, Integer scopeType);

    /**
     * 删除文档（含向量清理）
     */
    void deleteDocument(Long docId);

    /**
     * 删除文档并校验归属（C端用，非本人文档拒绝删除）
     *
     * @param docId  文档ID
     * @param userId 当前用户；为空则不校验归属
     */
    void deleteDocument(Long docId, Long userId);

    /**
     * 查询文档切片（供管理端查看、C端预览与评测核对）
     */
    List<GyKbChunk> listChunks(Long docId);

    /**
     * 知识库问答：检索 Top-K -> 拼 Prompt -> 生成答案 -> 回填出处。
     * <p>
     * 只依据检索命中的片段作答；引用列表直接复用检索结果，不做任何改写，
     * 保证 headingPath 与检索命中逐字一致。检索为空时直接返回「无法回答」，不调用模型。
     *
     * @param userId    当前用户（放行其个人资料，为空按 1L 处理）
     * @param subjectId 限定科目，可为空
     * @param question  用户问题
     * @return 答案 + 引用出处 + 命中条数 + 端到端耗时
     */
    KbChatVo chat(Long userId, Long subjectId, String question);

    /**
     * 按文档重新向量化：原地重切分 + 重建向量，保留文档记录本身（不丢 relativePath / sourceType 等字段）。
     *
     * @param docId 文档ID
     * @return 重切后的切片数
     */
    int reVectorize(Long docId);
}