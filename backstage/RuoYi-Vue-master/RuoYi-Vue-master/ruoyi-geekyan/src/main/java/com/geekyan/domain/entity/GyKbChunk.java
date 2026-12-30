package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 知识文档切片表 gy_kb_chunk
 */
@Data
@TableName("gy_kb_chunk")
public class GyKbChunk implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 知识块ID */
    @TableId(value = "chunk_id", type = IdType.AUTO)
    private Long chunkId;

    /** 所属文档ID */
    private Long docId;

    /** 所属用户ID（冗余便于隔离校验） */
    private Long userId;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID */
    private Long chapterId;

    /** 在文档中的顺序下标 */
    private Integer chunkIndex;

    /** Markdown标题面包屑（如 操作系统 > 内存管理 > 页表） */
    private String headingPath;

    /** 切片文本内容 */
    private String content;

    /** 字符长度 */
    private Integer charLength;

    /** Qdrant向量库Point UUID */
    private String vectorId;

    /** 扩展元数据（JSON） */
    private String metaJson;

    private Date createTime;
}