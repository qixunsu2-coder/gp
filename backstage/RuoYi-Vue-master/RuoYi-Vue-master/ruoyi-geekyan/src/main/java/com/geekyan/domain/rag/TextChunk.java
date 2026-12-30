package com.geekyan.domain.rag;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档切片结果载体：切分器产出的最小单元，携带标题面包屑。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TextChunk {

    /** 在文档中的顺序下标（从 0 开始） */
    private Integer index;

    /** 标题面包屑，如「第1章-计算机网络概述 > 1.1 计算机网络是什么 > 核心功能」 */
    private String headingPath;

    /** 切片正文 */
    private String content;

    /** 正文字符长度 */
    private Integer charLength;
}