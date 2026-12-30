package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 核心知识点表 gy_knowledge_point
 */
@Data
@TableName("gy_knowledge_point")
public class GyKnowledgePoint implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 知识点ID */
    @TableId(value = "kp_id", type = IdType.AUTO)
    private Long kpId;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID */
    private Long chapterId;

    /** 知识点名称 */
    private String kpName;

    /** 基础难度系数(1简单~5困难) */
    private Integer baseDifficulty;

    /** 考点简要说明 */
    private String description;

    private Date createTime;
}