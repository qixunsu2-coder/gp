package com.geekyan.domain.vo;

import com.geekyan.domain.rag.RetrievedChunk;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 知识库问答结果：答案 + 引用出处。
 * <p>
 * references 直接复用检索命中结果，不经过模型改写，保证出处可回溯、可评测。
 */
@Data
public class KbChatVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 模型生成的答案（检索为空时为固定的「无法回答」文案） */
    private String answer;

    /** 引用出处（与检索 Top-K 逐条一致：fileName / headingPath / score / content） */
    private List<RetrievedChunk> references;

    /** 检索命中条数 */
    private Integer retrievedCount;

    /** 端到端耗时（检索 + 生成，毫秒） */
    private Long costMs;
}