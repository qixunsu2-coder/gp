package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 知识库文档表 gy_kb_document
 */
@Data
@TableName("gy_kb_document")
public class GyKbDocument implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 上传用户ID */
    private Long userId;

    /** 所属科目ID */
    private Long subjectId;

    /** 文件名 */
    private String fileName;

    /** 解析状态（见 DocStatusEnum） */
    private String status;

    /** 切片数量 */
    private Integer chunkCount;

    /** 逻辑删除标志 */
    private String delFlag;

    private Date createTime;

    // TODO: 按表结构补充字段（文件路径、文件大小、失败原因等）
}
