package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 练习记录表 gy_practice_record
 */
@Data
@TableName("gy_practice_record")
public class GyPracticeRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 知识点ID */
    private Long knowledgeId;

    /** 是否答对（0错 1对） */
    private String isCorrect;

    /** 错误类型（见 ErrorTypeEnum） */
    private String errorType;

    /** 逻辑删除标志 */
    private String delFlag;

    private Date createTime;
}
