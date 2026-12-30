package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI对练作答流水表 gy_practice_record
 */
@Data
@TableName("gy_practice_record")
public class GyPracticeRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 对练作答记录ID */
    @TableId(value = "record_id", type = IdType.AUTO)
    private Long recordId;

    /** 所属用户ID */
    private Long userId;

    /** 关联对练会话ID */
    private Long sessionId;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID */
    private Long chapterId;

    /** 关联知识点ID */
    private Long kpId;

    /** 题干内容 */
    private String questionContent;

    /** 参考答案与解析 */
    private String standardAnswer;

    /** 用户作答内容 */
    private String userAnswer;

    /** 是否答对（0错 1对） */
    private Integer isCorrect;

    /** 作答耗时（秒） */
    private Integer costSeconds;

    /** 易错类型（概念混淆/边界遗漏/计算失误等，见 ErrorTypeEnum） */
    private String errorType;

    /** 题目难度（1~5） */
    private Integer difficulty;

    /** 作答时间 */
    private Date createTime;
}