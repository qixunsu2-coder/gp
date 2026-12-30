package com.geekyan.manager.ai;

import com.geekyan.domain.entity.GyAiMessage;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 会话上下文压缩：历史超过阈值时，把最早的一段压成一条摘要，只把摘要 + 最近若干条送进模型。
 * <p>
 * 关键约束：{@code gy_ai_message} 里的原文一条都不删，压缩只作用于「本次请求送给模型的上下文」。
 * 摘要本身是有损的，数据库必须保留可回溯的完整对话，否则会话记录与论文评估都会失真。
 */
@Component
public class ContextCompressManager {

    private static final Logger log = LoggerFactory.getLogger(ContextCompressManager.class);

    /** 摘要提示词：只允许压缩既有信息，禁止补充推断，避免摘要阶段引入幻觉 */
    private static final String SUMMARY_SYSTEM_PROMPT = """
            你是对话摘要助手。把给定的历史对话压缩成不超过 200 字的中文摘要。
            只保留：用户想解决的问题、已经确认的事实与结论、尚未解决的分歧。
            不要编造原文没有的内容，不要输出「以下是摘要」之类的套话。
            """;

    /** 单条历史消息进摘要前的截断长度，防止摘要提示词本身超出上下文 */
    private static final int SNIPPET_LIMIT = 300;

    /** 摘要失败时的占位文本，保证对话可继续而不是整轮报错 */
    private static final String SUMMARY_FALLBACK = "（此前对话较长，摘要生成失败，已省略较早内容）";

    @Autowired
    private ChatModel chatModel;

    /**
     * 按需压缩历史消息
     *
     * @param dbHistory   数据库里的完整历史（按时间正序）
     * @param keep        保留的最近消息条数
     * @param onSummarize 压缩即将发生时触发（用于推送 SSE summarize 事件通知前端）
     * @return 可直接送入模型的 LangChain4j 消息列表
     */
    public List<ChatMessage> compressIfNeeded(List<GyAiMessage> dbHistory, int keep, Runnable onSummarize) {
        List<GyAiMessage> history = dbHistory == null ? Collections.emptyList() : dbHistory;
        if (history.size() <= keep) {
            return toChatMessages(history);
        }
        int cut = history.size() - Math.max(keep, 1);
        while (cut > 0 && "tool".equals(history.get(cut).getRole())) {
            cut--;
        }
        if (cut <= 0) {
            return toChatMessages(history);
        }
        if (onSummarize != null) {
            onSummarize.run();
        }
        String summary = summarize(history.subList(0, cut));
        List<ChatMessage> messages = new ArrayList<>(keep + 1);
        messages.add(UserMessage.from("此前对话摘要：" + summary));
        messages.addAll(toChatMessages(history.subList(cut, history.size())));
        return messages;
    }

    /**
     * 把 0..cut 段历史交给同步模型压成摘要；失败时退化为占位文本，不中断对话
     */
    private String summarize(List<GyAiMessage> older) {
        StringBuilder sb = new StringBuilder(1024);
        for (GyAiMessage msg : older) {
            sb.append(msg.getRole()).append("：").append(snippet(msg.getContent())).append('\n');
        }
        try {
            String summary = chatModel.chat(Arrays.asList(
                    SystemMessage.from(SUMMARY_SYSTEM_PROMPT),
                    UserMessage.from(sb.toString()))).aiMessage().text();
            if (summary == null || summary.trim().isEmpty()) {
                return SUMMARY_FALLBACK;
            }
            return summary.trim();
        } catch (Exception ex) {
            log.warn("上下文摘要生成失败，退化为占位文本：{}", ex.getMessage());
            return SUMMARY_FALLBACK;
        }
    }

    /**
     * 数据库消息转 LangChain4j 消息；tool 与未知角色跳过，
     * 因为它们的原始 tool_call_id 关联信息不在本表，单发会破坏消息序列合法性
     */
    private List<ChatMessage> toChatMessages(List<GyAiMessage> messages) {
        List<ChatMessage> result = new ArrayList<>(messages.size());
        for (GyAiMessage msg : messages) {
            if (msg == null || msg.getContent() == null || msg.getContent().isEmpty()) {
                continue;
            }
            String role = msg.getRole();
            if ("assistant".equals(role)) {
                result.add(AiMessage.from(msg.getContent()));
            } else if ("user".equals(role)) {
                result.add(UserMessage.from(msg.getContent()));
            }
        }
        return result;
    }

    private String snippet(String content) {
        if (content == null) {
            return "";
        }
        String flat = content.replace('\n', ' ').trim();
        return flat.length() <= SNIPPET_LIMIT ? flat : flat.substring(0, SNIPPET_LIMIT) + "…";
    }
}