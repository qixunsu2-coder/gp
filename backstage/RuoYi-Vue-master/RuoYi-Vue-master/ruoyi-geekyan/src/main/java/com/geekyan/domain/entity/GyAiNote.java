package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI记录本表 gy_ai_note
 * <p>
 * 辅导/对练过程沉淀的笔记，可一键回流个人资料库（is_synced_to_kb）。
 */
@Data
@TableName("gy_ai_note")
public class GyAiNote implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 笔记ID */
    @TableId(value = "note_id", type = IdType.AUTO)
    private Long noteId;

    /** 所属用户ID */
    private Long userId;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID */
    private Long chapterId;

    /** 关联知识点ID */
    private Long kpId;

    /** 来源（1AI辅导 2AI对练） */
    private Integer sourceType;

    /** 来源ID（session_id 或 record_id） */
    private Long sourceId;

    /** 笔记标题 */
    private String title;

    /** 笔记正文 */
    private String content;

    /** 知识点难度（1~5） */
    private Integer difficulty;

    /** 易错类型标签 */
    private String errorType;

    /** 内容指纹（用于简单去重） */
    private String contentHash;

    /** 是否已纳入复习池（0否 1是） */
    private Integer inReviewPool;

    /** 是否已回流至个人资料库（0否 1是） */
    private Integer isSyncedToKb;

    private Date createTime;

    private Date updateTime;
}