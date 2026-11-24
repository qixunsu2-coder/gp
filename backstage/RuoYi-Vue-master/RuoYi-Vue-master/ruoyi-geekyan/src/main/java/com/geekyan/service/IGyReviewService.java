package com.geekyan.service;

import com.geekyan.domain.dto.PracticeSubmitDto;
import com.geekyan.domain.vo.AnalyticsDashboardVo;

import java.util.List;

/**
 * 复习与学情业务接口：自适应复习算法（SM-2 改进版）、三级学情计算。
 */
public interface IGyReviewService {

    /**
     * 提交练习结果，更新记忆强度并计算下次复习时间
     */
    void submitPractice(Long userId, PracticeSubmitDto dto);

    /**
     * 查询今日到期复习项
     */
    List<?> listTodayReviews(Long userId);

    /**
     * 三级学情计算（掌握/薄弱/未学）仪表盘数据
     */
    AnalyticsDashboardVo buildDashboard(Long userId);

    // TODO: 每日学情快照统计（供定时任务调用）
}
