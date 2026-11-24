package com.geekyan.domain.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 学情分析仪表盘返回（三级学情：掌握/薄弱/未学）
 */
@Data
public class AnalyticsDashboardVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 三级学情统计 */
    private List<SubjectStats> subjects;

    /** 每日学习/复习趋势 */
    private List<TrendPoint> trend;

    @Data
    public static class SubjectStats {
        /** 科目编码 */
        private String subjectCode;
        /** 已掌握知识点数 */
        private Integer mastered;
        /** 薄弱知识点数 */
        private Integer weak;
        /** 未学习知识点数 */
        private Integer unlearned;
    }

    @Data
    public static class TrendPoint {
        private String date;
        private Integer practiceCount;
        private Integer correctRate;
    }
}
