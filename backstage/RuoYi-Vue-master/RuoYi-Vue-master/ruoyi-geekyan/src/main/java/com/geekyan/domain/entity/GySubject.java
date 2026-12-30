package com.geekyan.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 考研科目与学科提示词表 gy_subject
 */
@Data
@TableName("gy_subject")
public class GySubject implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 科目ID */
    @TableId(value = "subject_id", type = IdType.AUTO)
    private Long subjectId;

    /** 科目编码(DS/CO/OS/CN) */
    private String subjectCode;

    /** 科目名称 */
    private String subjectName;

    /** 该学科专属系统提示词 */
    private String systemPrompt;

    /** 排序号 */
    private Integer sortOrder;

    private Date createTime;
}