package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 知识库文档切片表 gy_kb_chunk
 */
@Data
@TableName("gy_kb_chunk")
public class GyKbChunk implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属文档ID */
    private Long docId;

    /** 切片序号 */
    private Integer chunkIndex;

    /** 切片文本内容 */
    private String content;

    /** 是否已向量化（0否 1是） */
    private String vectorized;

    /** 逻辑删除标志 */
    private String delFlag;

    private Date createTime;
}
