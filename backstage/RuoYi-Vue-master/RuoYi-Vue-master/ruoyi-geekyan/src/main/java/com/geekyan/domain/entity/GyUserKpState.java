package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

/**
 * 复习池与用户知识点状态表 gy_review_item
 * <p>
 * 每个「用户 + 复习项」一行，记录掌握度、连续错误次数、当前调度间隔与优先级，
 * 是自适应复习（模块5）与学情诊断（模块7）的唯一状态真源。
 */
@Data
@TableName("gy_review_item")
public class GyUserKpState implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 复习项ID */
    @TableId(value = "item_id", type = IdType.AUTO)
    private Long itemId;

    /** 所属用户ID */
    private Long userId;

    /** 复习项类型（1知识点 2AI笔记 3对练错题） */
    private Integer itemType;

    /** 关联实体ID（kp_id / note_id / record_id） */
    private Long refId;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID */
    private Long chapterId;

    /** 关联知识点ID */
    private Long kpId;

    /** 难度系数（1~5） */
    private Integer difficulty;

    /** 累计作答/复习次数 */
    private Integer totalAttempts;

    /** 累计正确次数 */
    private Integer correctCount;

    /** 累计错误次数 */
    private Integer errorCount;

    /** 当前连续错误次数 */
    private Integer consecutiveErrors;

    /** 最近5次结果序列（如 1,0,1,1,1） */
    private String recentResults;

    /** 当前掌握度（0.00~100.00） */
    private BigDecimal masteryScore;

    /** 当前调度间隔（天） */
    private Integer currentIntervalDays;

    /** 复习优先级分值（越大越优先） */
    private BigDecimal reviewPriority;

    /** 上次复习时间 */
    private Date lastReviewTime;

    /** 下一次计划复习时间 */
    private Date nextReviewTime;

    private Date createTime;

    private Date updateTime;
}