package com.geekyan.enums;

/**
 * 错题错误类型枚举
 */
public enum ErrorTypeEnum {

    /** 概念不清 */
    CONCEPT("1", "概念不清"),

    /** 计算失误 */
    CALCULATION("2", "计算失误"),

    /** 审题偏差 */
    MISREAD("3", "审题偏差"),

    /** 遗忘（记忆衰退） */
    FORGOTTEN("4", "遗忘");

    private final String code;
    private final String label;

    ErrorTypeEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
