package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI辅导与对练会话表 gy_ai_session
 */
@Data
@TableName("gy_ai_session")
public class GyAiSession implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 会话ID */
    @TableId(value = "session_id", type = IdType.AUTO)
    private Long sessionId;

    /** 所属用户ID */
    private Long userId;

    /** 所属科目ID */
    private Long subjectId;

    /** 指定知识点ID（对练模式使用） */
    private Long kpId;

    /** 会话类型（1多学科辅导 2AI对练） */
    private Integer sessionType;

    /** 会话标题 */
    private String title;

    /** 是否开启个人资料库RAG（0否 1是） */
    private Integer useRag;

    /** 状态（1进行中 2已结束） */
    private Integer status;

    private Date createTime;

    private Date updateTime;
}