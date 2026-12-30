package com.geekyan.controller.app;

import com.geekyan.service.IGySubjectService;
import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * C端：科目 / 章节 / 知识点体系查询接口（建会话、选题练习的前置数据）。
 */
@RestController
@RequestMapping("/app/subject")
public class GySubjectController {

    @Autowired
    private IGySubjectService subjectService;

    /**
     * 科目列表
     */
    @GetMapping("/list")
    public AjaxResult list() {
        return AjaxResult.success(subjectService.listSubjects());
    }

    /**
     * 章节列表
     */
    @GetMapping("/chapters")
    public AjaxResult chapters(@RequestParam Long subjectId) {
        return AjaxResult.success(subjectService.listChaptersBySubject(subjectId));
    }

    /**
     * 知识点列表
     */
    @GetMapping("/knowledge-points")
    public AjaxResult knowledgePoints(@RequestParam Long chapterId) {
        return AjaxResult.success(subjectService.listKnowledgePointsByChapter(chapterId));
    }
}