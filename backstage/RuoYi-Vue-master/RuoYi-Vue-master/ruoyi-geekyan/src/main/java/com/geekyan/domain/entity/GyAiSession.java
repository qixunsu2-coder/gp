package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 对话会话表 gy_ai_session
 */
@Data
@TableName("gy_ai_session")
public class GyAiSession implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 会话标题 */
    private String title;

    /** 逻辑删除标志 */
    private String delFlag;

    private Date createTime;

    // TODO: 按表结构补充字段（科目ID、消息数等）
}
