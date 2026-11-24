package com.geekyan.service;

import java.util.List;

import com.geekyan.domain.entity.GyKbDocument;

/**
 * 知识库业务接口：文档上传解析、切片向量化、状态管理。
 */
public interface IGyKbService {

    /**
     * 上传并异步解析文档（切分 -> 向量化 -> 状态流转）
     */
    void uploadDocument(Long userId, Long subjectId, String fileName, String text);

    /**
     * 查询科目下文档列表
     */
    List<GyKbDocument> listDocuments(Long subjectId);

    /**
     * 删除文档（含向量清理）
     */
    void deleteDocument(Long docId);

    // TODO: 按文档重新向量化（供管理端复用）
}
