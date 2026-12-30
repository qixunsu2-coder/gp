package com.geekyan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.geekyan.domain.entity.GyChapter;
import com.geekyan.domain.entity.GyKnowledgePoint;
import com.geekyan.domain.entity.GySubject;
import com.geekyan.mapper.GyChapterMapper;
import com.geekyan.mapper.GyKnowledgePointMapper;
import com.geekyan.mapper.GySubjectMapper;
import com.geekyan.service.IGySubjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 科目与章节体系查询实现。
 */
@Service
public class GySubjectServiceImpl implements IGySubjectService {

    @Autowired
    private GySubjectMapper subjectMapper;

    @Autowired
    private GyChapterMapper chapterMapper;

    @Autowired
    private GyKnowledgePointMapper knowledgePointMapper;

    @Override
    public List<GySubject> listSubjects() {
        LambdaQueryWrapper<GySubject> wrapper = new LambdaQueryWrapper<GySubject>()
                .select(GySubject::getSubjectId, GySubject::getSubjectCode,
                        GySubject::getSubjectName, GySubject::getSortOrder)
                .orderByAsc(GySubject::getSortOrder);
        return subjectMapper.selectList(wrapper);
    }

    @Override
    public List<GyChapter> listChaptersBySubject(Long subjectId) {
        if (subjectId == null) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<GyChapter> wrapper = new LambdaQueryWrapper<GyChapter>()
                .eq(GyChapter::getSubjectId, subjectId)
                .orderByAsc(GyChapter::getSortOrder);
        return chapterMapper.selectList(wrapper);
    }

    @Override
    public List<GyKnowledgePoint> listKnowledgePointsByChapter(Long chapterId) {
        if (chapterId == null) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<GyKnowledgePoint> wrapper = new LambdaQueryWrapper<GyKnowledgePoint>()
                .eq(GyKnowledgePoint::getChapterId, chapterId)
                .orderByAsc(GyKnowledgePoint::getKpId);
        return knowledgePointMapper.selectList(wrapper);
    }
}