package com.geekyan.service.impl;

import com.geekyan.domain.dto.PracticeSubmitDto;
import com.geekyan.domain.vo.AnalyticsDashboardVo;
import com.geekyan.service.IGyReviewService;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 复习与学情业务实现。
 */
@Service
public class GyReviewServiceImpl implements IGyReviewService {

    @Override
    public void submitPractice(Long userId, PracticeSubmitDto dto) {
        // TODO: 答对 -> 记忆强度+1，按 ReviewConstants 间隔数组推进下次复习时间；
        //       答错 -> 记忆强度-1，缩短复习间隔并记入错题
    }

    @Override
    public List<?> listTodayReviews(Long userId) {
        // TODO: 查询 next_review_time <= 当前时间的复习计划
        return Collections.emptyList();
    }

    @Override
    public AnalyticsDashboardVo buildDashboard(Long userId) {
        // TODO: 聚合三级学情（掌握/薄弱/未学）占比与趋势
        return new AnalyticsDashboardVo();
    }
}
