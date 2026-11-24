package com.geekyan.controller.app;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C端：知识库接口（科目资料列表、文档上传、处理进度查询）。
 */
@RestController
@RequestMapping("/app/kb")
public class GyKbController {

    /**
     * 科目下文档列表
     */
    @GetMapping("/docs")
    public AjaxResult listDocs(Long subjectId) {
        // TODO: 调用 IGyKbService 查询文档及解析状态
        return AjaxResult.success();
    }

    // TODO: 上传文档(MultipartFile)、删除文档、文档切片预览
}
