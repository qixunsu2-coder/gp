package com.geekyan.domain.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 会话展示对象
 */
@Data
public class SessionVo implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long sessionId;

    /** 会话标题 */
    private String title;

    /** 科目ID */
    private Long subjectId;

    private Date createTime;

    // TODO: 按前端需要补充最近一条消息摘要等字段
}
