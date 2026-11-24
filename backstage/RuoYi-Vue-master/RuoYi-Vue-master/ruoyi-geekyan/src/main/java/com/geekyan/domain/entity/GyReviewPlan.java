package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 复习计划表 gy_review_plan
 */
@Data
@TableName("gy_review_plan")
public class GyReviewPlan implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 知识点ID */
    private Long knowledgeId;

    /** 记忆强度（等级 0-5） */
    private Integer memoryLevel;

    /** 复习次数 */
    private Integer reviewCount;

    /** 下次复习时间 */
    private Date nextReviewTime;

    /** 逻辑删除标志 */
    private String delFlag;

    private Date createTime;
}
