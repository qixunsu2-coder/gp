package com.geekyan.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 文本清洗工具：用于文档解析后的内容规整。
 */
public final class MarkdownCleanUtil {

    private MarkdownCleanUtil() {
    }

    /**
     * 计算文本的 SHA-256 指纹（用于导入幂等判重）
     */
    public static String sha256(String content) {
        String text = content == null ? "" : content;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("计算内容指纹失败", ex);
        }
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
        // 去除 HTML 标签：仅匹配形如 <br>、</div>、<!-- --> 的真实标签，
        // 且内部不允许出现 < 或 >，避免把「a < b ... c > d」这类数学/代码符号当作标签整段吞掉
        text = text.replaceAll("<[a-zA-Z/!][^<>]*>", "");
        // 合并 3 个以上连续换行为 2 个
        text = text.replaceAll("\n{3,}", "\n\n");
        return text.trim();
    }
}