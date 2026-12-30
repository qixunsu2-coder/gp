package com.geekyan.service;

import com.geekyan.domain.entity.GyChapter;
import com.geekyan.domain.entity.GyKnowledgePoint;
import com.geekyan.domain.entity.GySubject;

import java.util.List;

/**
 * 科目与章节体系查询接口（只读，供前端选择科目/章节/知识点）。
 */
public interface IGySubjectService {

    /**
     * 查询全部科目（按 sort_order 升序，不含系统提示词）
     */
    List<GySubject> listSubjects();

    /**
     * 查询某科目下的章节（按 sort_order 升序）
     */
    List<GyChapter> listChaptersBySubject(Long subjectId);

    /**
     * 查询某章节下的知识点（按 kp_id 升序）
     */
    List<GyKnowledgePoint> listKnowledgePointsByChapter(Long chapterId);
}