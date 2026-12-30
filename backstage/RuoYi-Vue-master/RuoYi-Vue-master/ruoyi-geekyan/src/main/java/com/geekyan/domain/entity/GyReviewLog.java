package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

/**
 * 自适应复习调度变化日志表 gy_review_log
 * <p>
 * 每次复习完成写一行，记录「旧间隔 → 新间隔」「旧优先级 → 新优先级」及原因，
 * 是论文里画复习间隔演进曲线、验证调度算法有效性的实验数据来源。
 */
@Data
@TableName("gy_review_log")
public class GyReviewLog implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 调度日志ID */
    @TableId(value = "log_id", type = IdType.AUTO)
    private Long logId;

    /** 关联复习项ID（gy_review_item.item_id） */
    private Long itemId;

    /** 所属用户ID */
    private Long userId;

    /** 关联知识点ID */
    private Long kpId;

    /** 复习表现（0未掌握/答错 1模糊 2掌握/答对） */
    private Integer reviewResult;

    /** 本次复习耗时（秒） */
    private Integer costSeconds;

    /** 调整前间隔（天） */
    private Integer oldIntervalDays;

    /** 调整后间隔（天） */
    private Integer newIntervalDays;

    /** 调整前优先级 */
    private BigDecimal oldPriority;

    /** 调整后优先级 */
    private BigDecimal newPriority;

    /** 调度调整原因说明 */
    private String adjustReason;

    /** 复习完成时间 */
    private Date createTime;
}