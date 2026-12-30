package com.geekyan.enums;

/**
 * 408 科目编码枚举：与 V2__seed_reference_data.sql 中的 gy_subject 一一对应。
 * <p>
 * 编码同时用于「语料目录名 -> 科目ID」的映射（VesselPaper 一级目录 CN/CO/DS/OS）。
 */
public enum SubjectCodeEnum {

    /** 数据结构 */
    DS("DS", "数据结构", 1L),

    /** 计算机组成原理 */
    CO("CO", "计算机组成原理", 2L),

    /** 操作系统 */
    OS("OS", "操作系统", 3L),

    /** 计算机网络 */
    CN("CN", "计算机网络", 4L);

    private final String code;
    private final String label;
    private final Long subjectId;

    SubjectCodeEnum(String code, String label, Long subjectId) {
        this.code = code;
        this.label = label;
        this.subjectId = subjectId;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    /**
     * 按编码取枚举（大小写不敏感），未匹配返回 null
     */
    public static SubjectCodeEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (SubjectCodeEnum item : values()) {
            if (item.code.equals(normalized)) {
                return item;
            }
        }
        return null;
    }

    /**
     * 按编码取科目ID，未匹配返回 null
     */
    public static Long resolveSubjectId(String code) {
        SubjectCodeEnum item = fromCode(code);
        return item == null ? null : item.subjectId;
    }

    /**
     * 按科目ID反查编码，未匹配返回 null
     */
    public static String codeOf(Long subjectId) {
        if (subjectId == null) {
            return null;
        }
        for (SubjectCodeEnum item : values()) {
            if (item.subjectId.equals(subjectId)) {
                return item.code;
            }
        }
        return null;
    }
}