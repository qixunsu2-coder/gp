package com.geekyan.manager.rag;

import org.springframework.stereotype.Component;

/**
 * 文档切分封装：PDF/Word/Markdown 解析与按语义分段。
 */
@Component
public class DocSplitManager {

    /**
     * 将文档文本切分为切片列表
     *
     * @param text        清洗后的文档纯文本
     * @param maxSegment  单片最大字符数（默认参考 RagConstants）
     * @param overlapSize 相邻切片重叠字符数
     * @return 切片文本列表
     */
    public java.util.List<String> split(String text, int maxSegment, int overlapSize) {
        // TODO: 使用 langchain4j DocumentSplitters 递归切分
        return java.util.Collections.emptyList();
    }
}
