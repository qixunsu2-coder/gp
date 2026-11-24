package com.geekyan.enums;

/**
 * 知识库文档解析状态枚举
 */
public enum DocStatusEnum {

    /** 已上传，待解析 */
    UPLOADED("0", "待解析"),

    /** 解析切分中 */
    PARSING("1", "解析中"),

    /** 向量化中 */
    VECTORING("2", "向量化中"),

    /** 完成 */
    READY("3", "已完成"),

    /** 失败 */
    FAILED("4", "失败");

    private final String code;
    private final String label;

    DocStatusEnum(String code, String label) {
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
