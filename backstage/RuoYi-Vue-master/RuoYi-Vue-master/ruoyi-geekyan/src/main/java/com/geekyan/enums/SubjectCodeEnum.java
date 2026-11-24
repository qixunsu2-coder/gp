package com.geekyan.enums;

/**
 * 科目编码枚举
 */
public enum SubjectCodeEnum {

    MATH("math", "数学"),
    ENGLISH("english", "英语"),
    POLITICS("politics", "政治"),
    PROFESSIONAL("professional", "专业课");

    private final String code;
    private final String label;

    SubjectCodeEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    // TODO: 按实际科目体系调整编码与名称
}
