package com.geekyan.manager.rag;

import com.geekyan.constant.RagConstants;
import com.geekyan.domain.rag.TextChunk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文档切分封装：Markdown 标题感知切分，保留标题面包屑。
 * <p>
 * 设计要点：
 * 1. 只认「# 空格 标题」为标准标题；语料中的「#第1章-xxx/yyy」是 Obsidian 标签行，直接丢弃；
 * 2. ``` / ~~~ 围栏内的内容整体保留，不参与切分（避免 ASCII 图被截断）；
 * 3. 连续以 | 开头的表格行视为一个整体块，不被切散；
 * 4. 超长块按句末标点二次切分，短块回并到相邻块。
 */
@Component
public class DocSplitManager {

    /** 标准 Markdown 标题：# + 至少一个空格 + 标题文本 */
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+)$");

    /** Obsidian 标签行：# 紧跟非空白字符（如 #第1章-计算机网络概述/计算机网络的概念） */
    private static final Pattern TAG_LINE = Pattern.compile("^#+[^\\s#].*$");

    /** 代码围栏起始 */
    private static final Pattern FENCE = Pattern.compile("^(```|~~~).*$");

    /** 水平分隔线 */
    private static final Pattern RULE = Pattern.compile("^(-{3,}|\\*{3,}|_{3,})$");

    /** 句末切分边界 */
    private static final String SENTENCE_DELIMITERS = "。！？；\n";

    /**
     * 父级导语块的最大字符数，0 表示关闭该过滤。
     * <p>
     * 语料里存在「章首导语」这种只有一两句话、却把本章全部关键词都写进去的块
     * （如「第2章 栈和队列」下 48 字的"栈和队列是两种特殊的线性表……栈是后进先出，队列是先进先出"）。
     * 这类块信息密度低但关键词密度极高，短文本语义向量缺少上下文稀释，余弦分天然偏高，
     * 会在纯向量检索中抢走 Top-1，把真正的小节内容挤到后面。
     */
    @Value("${geekyan.chunk.filter.short-intro-length:0}")
    private int shortIntroLength;

    /**
     * 习题类块的标题关键词，命中则不入库。
     * <p>
     * 教材正文的「习题N（考研真题精选）」块里堆满题干关键词，属于题目而非知识，
     * 会在纯向量检索中霸榜、把真正的小节内容挤下去。
     * EX- 考点总结文档整体豁免（其「真题」子树是正当考点归纳，不能删）。
     */
    private static final String[] EXAM_HEADING_KEYWORDS = {"习题", "真题", "练习"};

    /**
     * 是否启用习题类块过滤（默认关闭）。
     */
    @Value("${geekyan.chunk.filter.exam-heading-enabled:false}")
    private boolean examHeadingEnabled;

    /**
     * 标题感知切分 Markdown 文本
     *
     * @param text           原始 Markdown 文本
     * @param maxSegment     单片最大字符数
     * @param overlapSize    相邻切片重叠字符数
     * @param headingPrefix  顶层前缀（一般传文件名或一级标题）
     * @return 切片列表（index 已从 0 连续编号）
     */
    public List<TextChunk> splitMarkdown(String text, int maxSegment, int overlapSize, String headingPrefix) {
        List<TextChunk> chunks = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return chunks;
        }
        int max = maxSegment > 0 ? maxSegment : RagConstants.CHUNK_MAX_SEGMENT;
        int overlap = Math.max(0, Math.min(overlapSize, max / 2));

        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);

        List<String> headingStack = new ArrayList<>();
        String prefix = headingPrefix == null ? "" : headingPrefix.trim();

        List<String> blockContents = new ArrayList<>();
        List<String> blockHeadings = new ArrayList<>();

        StringBuilder cur = new StringBuilder();
        String curHeading = prefix;
        boolean inFence = false;
        String fenceToken = null;
        boolean inTable = false;

        for (String line : lines) {
            String trimmed = line.trim();

            if (inFence) {
                cur.append(line).append('\n');
                if (trimmed.startsWith(fenceToken)) {
                    inFence = false;
                    flushBlock(blockContents, blockHeadings, cur, curHeading);
                }
                continue;
            }

            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                flushBlock(blockContents, blockHeadings, cur, curHeading);
                fenceToken = trimmed.startsWith("```") ? "```" : "~~~";
                inFence = true;
                inTable = false;
                cur.append(line).append('\n');
                continue;
            }

            if (TAG_LINE.matcher(trimmed).matches()) {
                flushBlock(blockContents, blockHeadings, cur, curHeading);
                inTable = false;
                continue;
            }

            Matcher headingMatcher = HEADING.matcher(trimmed);
            if (headingMatcher.matches()) {
                flushBlock(blockContents, blockHeadings, cur, curHeading);
                inTable = false;
                int level = headingMatcher.group(1).length();
                while (headingStack.size() >= level) {
                    headingStack.remove(headingStack.size() - 1);
                }
                headingStack.add(headingMatcher.group(2).trim());
                curHeading = buildHeadingPath(prefix, headingStack);
                cur.append(trimmed).append('\n');
                continue;
            }

            if (trimmed.isEmpty() || RULE.matcher(trimmed).matches()) {
                flushBlock(blockContents, blockHeadings, cur, curHeading);
                inTable = false;
                continue;
            }

            if (trimmed.startsWith("|")) {
                if (!inTable) {
                    flushBlock(blockContents, blockHeadings, cur, curHeading);
                }
                inTable = true;
                cur.append(line).append('\n');
                continue;
            }

            inTable = false;
            cur.append(line).append('\n');
        }
        flushBlock(blockContents, blockHeadings, cur, curHeading);

        if (blockContents.isEmpty()) {
            blockContents.add(normalized.trim());
            blockHeadings.add(prefix);
        }

        assembleChunks(chunks, blockContents, blockHeadings, prefix, max, overlap);
        List<TextChunk> result = mergeTinyChunks(chunks, max);
        result = dropExamHeadingChunks(result, prefix);
        result = dropShortParentIntros(result, prefix);
        return result;
    }

    /**
     * 兼容旧签名：仅返回切片正文
     */
    public List<String> split(String text, int maxSegment, int overlapSize) {
        List<TextChunk> chunks = splitMarkdown(text, maxSegment, overlapSize, null);
        List<String> contents = new ArrayList<>(chunks.size());
        for (TextChunk chunk : chunks) {
            contents.add(chunk.getContent());
        }
        return contents;
    }

    /**
     * 将块按 maxSegment 组装为切片，超长块二次切分，跨片保留 overlap 尾巴
     */
    private void assembleChunks(List<TextChunk> chunks, List<String> blockContents, List<String> blockHeadings,
                                String prefix, int maxSegment, int overlapSize) {
        StringBuilder buffer = new StringBuilder();
        String bufferHeading = prefix;
        String carry = "";

        for (int i = 0; i < blockContents.size(); i++) {
            String content = blockContents.get(i);
            String heading = blockHeadings.get(i);

            if (buffer.length() > 0 && !heading.equals(bufferHeading)) {
                emit(chunks, bufferHeading, buffer.toString(), overlapSize);
                buffer.setLength(0);
                carry = "";
            }

            if (content.length() > maxSegment) {
                if (buffer.length() > 0) {
                    carry = emit(chunks, bufferHeading, buffer.toString(), overlapSize);
                    buffer.setLength(0);
                }
                if (isFenceBlock(content)) {
                    for (String piece : splitFenceBlock(content, maxSegment)) {
                        emit(chunks, heading, piece, 0);
                    }
                    carry = "";
                    bufferHeading = heading;
                    continue;
                }
                for (String piece : splitLongBlock(content, maxSegment, overlapSize)) {
                    carry = emit(chunks, heading, piece, overlapSize);
                }
                bufferHeading = heading;
                continue;
            }

            boolean willOverflow = buffer.length() > 0
                    && buffer.length() + 2 + content.length() > maxSegment;
            if (willOverflow) {
                carry = emit(chunks, bufferHeading, buffer.toString(), overlapSize);
                buffer.setLength(0);
            }

            if (buffer.length() == 0) {
                bufferHeading = heading;
                if (!carry.isEmpty() && carry.length() + 2 + content.length() <= maxSegment) {
                    buffer.append(carry).append("\n\n");
                }
            } else {
                buffer.append("\n\n");
            }
            buffer.append(content);
        }

        if (buffer.length() > 0) {
            emit(chunks, bufferHeading, buffer.toString(), overlapSize);
        }
    }

    /**
     * 产出单个切片，返回用于下一片的重叠尾巴
     */
    private String emit(List<TextChunk> chunks, String heading, String content, int overlapSize) {
        String body = content == null ? "" : content.trim();
        if (body.isEmpty()) {
            return "";
        }
        chunks.add(new TextChunk(chunks.size(), heading == null ? "" : heading, body, body.length()));
        if (overlapSize <= 0 || body.length() <= overlapSize) {
            return "";
        }
        String tail = body.substring(body.length() - overlapSize);
        if (tail.contains("```") || tail.contains("~~~")) {
            return "";
        }
        for (int i = 0; i < tail.length(); i++) {
            if (SENTENCE_DELIMITERS.indexOf(tail.charAt(i)) >= 0) {
                String aligned = tail.substring(i + 1).trim();
                return aligned.length() >= RagConstants.CHUNK_MIN_SEGMENT ? aligned : "";
            }
        }
        return "";
    }

    /**
     * 是否为代码围栏块（以 ``` 或 ~~~ 开头）
     */
    private boolean isFenceBlock(String content) {
        String trimmed = content == null ? "" : content.trim();
        return trimmed.startsWith("```") || trimmed.startsWith("~~~");
    }

    /**
     * 代码围栏块按行切分，每片重新包裹围栏，保证任何切片都不会从代码中间开始
     */
    private List<String> splitFenceBlock(String content, int maxSegment) {
        List<String> pieces = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        String open = lines[0].trim();
        String fence = open.startsWith("```") ? "```" : "~~~";
        int endIndex = lines.length;
        if (lines.length > 1 && lines[lines.length - 1].trim().startsWith(fence)) {
            endIndex = lines.length - 1;
        }
        int budget = Math.max(64, maxSegment - open.length() - fence.length() - 4);
        StringBuilder piece = new StringBuilder();
        for (int i = 1; i < endIndex; i++) {
            String line = lines[i];
            if (piece.length() > 0 && piece.length() + 1 + line.length() > budget) {
                pieces.add(open + "\n" + piece + "\n" + fence);
                piece.setLength(0);
            }
            if (piece.length() > 0) {
                piece.append('\n');
            }
            piece.append(line);
        }
        if (piece.length() > 0) {
            pieces.add(open + "\n" + piece + "\n" + fence);
        }
        if (pieces.isEmpty()) {
            pieces.add(content.trim());
        }
        return pieces;
    }

    /**
     * 超长块按句末标点切分；单句仍超长则硬切
     */
    private List<String> splitLongBlock(String content, int maxSegment, int overlapSize) {
        List<String> pieces = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        StringBuilder sentence = new StringBuilder();

        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            sentence.append(c);
            if (SENTENCE_DELIMITERS.indexOf(c) >= 0) {
                if (piece.length() > 0 && piece.length() + sentence.length() > maxSegment) {
                    pieces.addAll(hardCutIfNeeded(piece.toString(), maxSegment, overlapSize));
                    piece.setLength(0);
                }
                piece.append(sentence);
                sentence.setLength(0);
            }
        }
        piece.append(sentence);
        if (piece.toString().trim().length() > 0) {
            pieces.addAll(hardCutIfNeeded(piece.toString(), maxSegment, overlapSize));
        }
        return pieces;
    }

    /**
     * 单段仍超过上限时按固定窗口硬切
     */
    private List<String> hardCutIfNeeded(String text, int maxSegment, int overlapSize) {
        List<String> out = new ArrayList<>();
        String body = text.trim();
        if (body.length() <= maxSegment) {
            if (!body.isEmpty()) {
                out.add(body);
            }
            return out;
        }
        int step = Math.max(1, maxSegment - overlapSize);
        int pos = 0;
        while (pos < body.length()) {
            int end = Math.min(pos + maxSegment, body.length());
            String piece = body.substring(pos, end).trim();
            if (!piece.isEmpty()) {
                out.add(piece);
            }
            if (end >= body.length()) {
                break;
            }
            pos += step;
        }
        return out;
    }

    /**
     * 合并同一叶子标题下的相邻小片：不跨小节，保证每片标题唯一对应其所属小节
     */
    private List<TextChunk> mergeTinyChunks(List<TextChunk> chunks, int maxSegment) {
        List<TextChunk> merged = new ArrayList<>();
        for (TextChunk chunk : chunks) {
            if (!merged.isEmpty()) {
                TextChunk last = merged.get(merged.size() - 1);
                boolean tiny = chunk.getContent().length() < RagConstants.CHUNK_MIN_SEGMENT;
                boolean fits = last.getContent().length() + 2 + chunk.getContent().length() <= maxSegment;
                boolean sameHeading = last.getHeadingPath().equals(chunk.getHeadingPath());
                if (tiny && fits && sameHeading) {
                    String combined = last.getContent() + "\n\n" + chunk.getContent();
                    last.setContent(combined);
                    last.setCharLength(combined.length());
                    continue;
                }
            }
            merged.add(chunk);
        }
        for (int i = 0; i < merged.size(); i++) {
            merged.get(i).setIndex(i);
        }
        return merged;
    }

    /**
     * 丢弃习题类块（标题命中关键词），仅作用于教材正文，EX- 考点总结文档整体豁免。
     * <p>
     * 若整篇都被判为习题（极端情况），则回退为不过滤，避免"切分结果为空"导致文档导入失败。
     */
    private List<TextChunk> dropExamHeadingChunks(List<TextChunk> chunks, String prefix) {
        if (!examHeadingEnabled) {
            return chunks;
        }
        if (prefix != null && prefix.startsWith(RagConstants.EXAM_SUMMARY_PREFIX)) {
            return chunks;
        }
        List<TextChunk> kept = new ArrayList<>(chunks.size());
        for (TextChunk chunk : chunks) {
            String heading = chunk.getHeadingPath() == null ? "" : chunk.getHeadingPath();
            boolean matched = false;
            for (String keyword : EXAM_HEADING_KEYWORDS) {
                if (heading.contains(keyword)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                kept.add(chunk);
            }
        }
        if (kept.isEmpty()) {
            return chunks;
        }
        for (int i = 0; i < kept.size(); i++) {
            kept.get(i).setIndex(i);
        }
        return kept;
    }

    /**
     * 丢弃"父级导语块"：块过短，且其标题是下一块标题的严格前缀（说明它是父级小节的开场白，而非某个叶子小节的内容）。
     * <p>
     * 判据是"标题前缀"而非单纯长度，因此不会误删本身就是叶子小节的短内容；
     * 这些导语的内容在其下属小节中都有展开，丢弃后仍可通过面包屑回溯。
     * EX- 考点总结文档豁免：其短块是刻意的考点归纳，且是评测宽松口径的答案源。
     */
    private List<TextChunk> dropShortParentIntros(List<TextChunk> chunks, String prefix) {
        if (shortIntroLength <= 0 || chunks.size() <= 1) {
            return chunks;
        }
        if (prefix != null && prefix.startsWith(RagConstants.EXAM_SUMMARY_PREFIX)) {
            return chunks;
        }
        List<TextChunk> kept = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            TextChunk current = chunks.get(i);
            boolean isParentIntro = false;
            if (i + 1 < chunks.size() && current.getContent() != null
                    && current.getContent().length() < shortIntroLength) {
                String currentHeading = current.getHeadingPath() == null ? "" : current.getHeadingPath();
                String nextHeading = chunks.get(i + 1).getHeadingPath() == null ? "" : chunks.get(i + 1).getHeadingPath();
                if (!currentHeading.isEmpty()
                        && nextHeading.startsWith(currentHeading + RagConstants.HEADING_SEPARATOR)) {
                    isParentIntro = true;
                }
            }
            if (!isParentIntro) {
                kept.add(current);
            }
        }
        if (kept.isEmpty()) {
            return chunks;
        }
        for (int i = 0; i < kept.size(); i++) {
            kept.get(i).setIndex(i);
        }
        return kept;
    }

    private String buildHeadingPath(String prefix, List<String> headingStack) {
        StringBuilder path = new StringBuilder();
        if (!prefix.isEmpty()) {
            path.append(prefix);
        }
        for (String heading : headingStack) {
            if (path.length() > 0) {
                path.append(RagConstants.HEADING_SEPARATOR);
            }
            path.append(heading);
        }
        return path.toString();
    }

    private void flushBlock(List<String> blockContents, List<String> blockHeadings,
                            StringBuilder cur, String heading) {
        String content = cur.toString().trim();
        cur.setLength(0);
        if (content.isEmpty()) {
            return;
        }
        if (isTitleOnly(content)) {
            return;
        }
        blockContents.add(content);
        blockHeadings.add(heading == null ? "" : heading);
    }

    /**
     * 块内容是否仅由标题行构成（无正文）。
     * <p>
     * 这类块单独成片时只有标题文本，语义信息极少，会稀释检索结果；
     * 其标题信息已通过 headingPath 面包屑保留在后续切片中，因此直接丢弃。
     */
    private boolean isTitleOnly(String content) {
        String[] lines = content.split("\n", -1);
        boolean hasHeading = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (HEADING.matcher(trimmed).matches()) {
                hasHeading = true;
                continue;
            }
            return false;
        }
        return hasHeading;
    }
}