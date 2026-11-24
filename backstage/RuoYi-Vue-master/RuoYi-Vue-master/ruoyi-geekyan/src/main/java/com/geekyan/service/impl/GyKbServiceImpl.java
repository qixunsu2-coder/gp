package com.geekyan.service.impl;

import com.geekyan.domain.entity.GyKbDocument;
import com.geekyan.service.IGyKbService;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 知识库业务实现：文档解析、切片、向量化状态机编排。
 */
@Service
public class GyKbServiceImpl implements IGyKbService {

    @Override
    public void uploadDocument(Long userId, Long subjectId, String fileName, String text) {
        // TODO: 异步（geekyanExecutor）：PDFBox/POI 解析 -> DocSplitManager 切分
        //       -> EmbeddingManager 向量化 -> QdrantVectorManager 写入 -> 状态流转
    }

    @Override
    public List<GyKbDocument> listDocuments(Long subjectId) {
        // TODO: 按科目查询文档列表
        return Collections.emptyList();
    }

    @Override
    public void deleteDocument(Long docId) {
        // TODO: 逻辑删除 + QdrantVectorManager.deleteDocVectors
    }
}
