package com.geekyan.util;

/**
 * 文本清洗工具：用于文档解析后的内容规整。
 */
public final class MarkdownCleanUtil {

    private MarkdownCleanUtil() {
    }

    /**
     * 清洗 Markdown 文本：去除图片链接、多余空行、HTML 标签等
     */
    public static String clean(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        // 去除图片语法 ![alt](url)
        String text = raw.replaceAll("!\\[[^\\]]*]\\([^)]*\\)", "");
        // 去除链接，仅保留文本
        text = text.replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1");
        // 去除 HTML 标签
        text = text.replaceAll("<[^>]+>", "");
        // 合并 3 个以上连续换行为 2 个
        text = text.replaceAll("\n{3,}", "\n\n");
        return text.trim();
    }
}
