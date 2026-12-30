package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI对话消息记录表 gy_ai_message
 * <p>
 * 会话历史、上下文压缩（ContextCompressManager）的数据来源。
 */
@Data
@TableName("gy_ai_message")
public class GyAiMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 消息ID */
    @TableId(value = "msg_id", type = IdType.AUTO)
    private Long msgId;

    /** 所属会话ID */
    private Long sessionId;

    /** 所属用户ID */
    private Long userId;

    /** 角色（user/assistant/tool） */
    private String role;

    /** 消息正文 */
    private String content;

    /** RAG命中的chunk列表及相似度分数（JSON，前端溯源与论文评估） */
    private String retrievedChunksJson;

    /** 本次触发的@Tool调用记录（JSON） */
    private String toolCallsJson;

    /** 本次消耗Token估算 */
    private Integer tokenUsage;

    private Date createTime;
}