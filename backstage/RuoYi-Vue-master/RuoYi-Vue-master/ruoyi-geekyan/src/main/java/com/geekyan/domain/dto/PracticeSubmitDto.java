package com.geekyan.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 练习提交入参
 */
@Data
public class PracticeSubmitDto {

    /** 练习批次ID */
    private Long practiceId;

    /** 答题明细 */
    private List<Item> items;

    @Data
    public static class Item {
        /** 知识点ID */
        private Long knowledgeId;
        /** 是否答对 */
        private Boolean correct;
        /** 错误类型（见 ErrorTypeEnum） */
        private String errorType;
    }
}
