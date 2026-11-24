package com.geekyan.controller.admin;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台：知识库管理接口（切片查看、重新向量化）。
 */
@RestController
@RequestMapping("/admin/kb")
public class GyAdminKbController {

    /**
     * 分页查看文档切片（含向量化状态）
     */
    @GetMapping("/chunks")
    public AjaxResult listChunks(Long docId, Integer pageNum, Integer pageSize) {
        // TODO: 调用管理端知识库服务分页查询切片
        return AjaxResult.success();
    }

    /**
     * 对指定文档重新切片并向量化
     */
    @PostMapping("/revectorize/{docId}")
    public AjaxResult revectorize(Long docId) {
        // TODO: 异步执行：删旧向量 -> 重新切分 -> 向量化写入
        return AjaxResult.success();
    }
}
