package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 学科章节表 gy_chapter
 */
@Data
@TableName("gy_chapter")
public class GyChapter implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 章节ID */
    @TableId(value = "chapter_id", type = IdType.AUTO)
    private Long chapterId;

    /** 所属科目ID */
    private Long subjectId;

    /** 章节名称 */
    private String chapterName;

    /** 排序号 */
    private Integer sortOrder;

    private Date createTime;
}