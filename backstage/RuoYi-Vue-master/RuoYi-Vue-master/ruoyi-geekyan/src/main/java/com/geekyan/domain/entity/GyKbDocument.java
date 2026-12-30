package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 个人学习资料文档表 gy_kb_document
 */
@Data
@TableName("gy_kb_document")
public class GyKbDocument implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 文档ID */
    @TableId(value = "doc_id", type = IdType.AUTO)
    private Long docId;

    /** 所属用户ID */
    private Long userId;

    /** 作用域（1个人资料 2示范公共资料） */
    private Integer scopeType;

    /** 所属科目ID */
    private Long subjectId;

    /** 所属章节ID（可选） */
    private Long chapterId;

    /** 原始文件名 */
    private String fileName;

    /** Zip批量导入时的相对路径 */
    private String relativePath;

    /** 文件类型（MD/TXT/AI_NOTE） */
    private String fileType;

    /** 文档类型（CHAPTER_NOTE章节讲解 / EXAM_SUMMARY考点总结，见 RagConstants） */
    private String docType;

    /** 来源（1用户上传 2AI笔记回流） */
    private Integer sourceType;

    /** 若为笔记回流，关联 gy_ai_note.note_id */
    private Long sourceNoteId;

    /** 服务器本地存储路径 */
    private String filePath;

    /** 配套静态图片目录 */
    private String assetDir;

    /** 清洗后的纯文本正文 */
    private String rawContent;

    /** 清洗后正文的SHA-256指纹（防重复导入） */
    private String contentHash;

    /** 切块长度参数 */
    private Integer chunkSize;

    /** 切块重叠长度 */
    private Integer chunkOverlap;

    /** 生成切片总数 */
    private Integer chunkCount;

    /** 向量化状态（0待处理 1处理中 2已完成 3失败，见 DocStatusEnum） */
    private Integer embedStatus;

    /** 失败原因说明 */
    private String errorMsg;

    private Date createTime;

    private Date updateTime;
}