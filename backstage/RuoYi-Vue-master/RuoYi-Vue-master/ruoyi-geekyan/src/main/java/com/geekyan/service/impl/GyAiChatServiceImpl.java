package com.geekyan.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.geekyan.constant.RagConstants;
import com.geekyan.domain.dto.ChatSendDto;
import com.geekyan.domain.entity.GyAiMessage;
import com.geekyan.domain.entity.GyAiSession;
import com.geekyan.domain.rag.RetrievedChunk;
import com.geekyan.domain.vo.SessionVo;
import com.geekyan.manager.ai.ChatLockManager;
import com.geekyan.manager.ai.ContextCompressManager;
import com.geekyan.manager.rag.QdrantVectorManager;
import com.geekyan.mapper.GyAiMessageMapper;
import com.geekyan.mapper.GyAiSessionMapper;
import com.geekyan.service.IGyAiChatService;
import com.ruoyi.common.exception.ServiceException;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * AI 对话业务实现。
 * <p>
 * 流式链路：会话锁 → 用户消息落库 → 历史压缩 → 可选 RAG 检索 → 流式生成 → 回答落库 → 解锁。
 * 所有耗时动作都在 {@code geekyanExecutor} 上执行，避免占住 Tomcat 请求线程。
 */
@Service
public class GyAiChatServiceImpl implements IGyAiChatService {

    private static final Logger log = LoggerFactory.getLogger(GyAiChatServiceImpl.class);

    /** 送进模型时保留的最近消息条数，超过则把更早的压成摘要 */
    private static final int KEEP_RECENT = 6;

    /**
     * 等待模型流结束的最长时间（秒）。
     * 必须小于 ChatLockManager 的 120 秒锁 TTL：锁先过期就失去互斥意义，
     * 而超时后再解锁会因 token 不匹配被 Lua 脚本拒绝，不会误删他人锁。
     */
    private static final long STREAM_TIMEOUT_SECONDS = 110L;

    /** 会话标题最大长度，取首条提问截断 */
    private static final int TITLE_LIMIT = 30;

    /** 未指定科目时会话归属的默认科目（gy_ai_session.subject_id 非空，取第一个科目 DS） */
    private static final Long DEFAULT_SUBJECT_ID = 1L;

    /** 会话类型：1 多学科辅导 */
    private static final int SESSION_TYPE_TUTOR = 1;

    private static final String NO_ANSWER_TEXT = "根据现有资料，无法回答该问题。";

    /**
     * 多轮对话系统提示词：比单轮知识库问答多一条「结合此前摘要理解追问」。
     * 用字符串拼接而非文本块，与 GyKbServiceImpl 保持同一写法。
     */
    private static final String CHAT_SYSTEM_PROMPT = String.join("\n",
            "你是极研AI学习助手，负责多学科专业课答疑与知识点讲解。",
            "必须严格遵守以下规则：",
            "1. 若【资料片段】给出了内容，只依据片段作答，不得使用片段之外的知识，不得编造、不得扩写。",
            "2. 若片段不足以回答问题，明确说明资料不足并给出「" + NO_ANSWER_TEXT + "」，不要猜测。",
            "3. 引用出处时，只能逐字复制片段中给出的「文件」与「出处」字段，不得改写、不得合并。",
            "4. 结合此前对话摘要理解用户的追问，回答使用简洁中文，可分点说明。");

    @Autowired
    private GyAiSessionMapper sessionMapper;

    @Autowired
    private GyAiMessageMapper messageMapper;

    @Autowired
    private ChatLockManager chatLockManager;

    @Autowired
    private ContextCompressManager contextCompressManager;

    @Autowired
    private QdrantVectorManager qdrantVectorManager;

    @Autowired
    private ChatModel chatModel;

    @Autowired
    private StreamingChatModel streamingChatModel;

    @Autowired
    @Qualifier("geekyanExecutor")
    private Executor geekyanExecutor;

    /**
     * 同步发送消息（非流式）：落库 → 压缩 → 检索 → 生成 → 落库，一次性返回完整回答。
     */
    @Override
    public String sendMessage(Long userId, ChatSendDto dto) {
        String question = dto == null || dto.getContent() == null ? "" : dto.getContent().trim();
        if (question.isEmpty()) {
            throw new ServiceException("消息内容不能为空");
        }
        GyAiSession session = dto.getSessionId() == null
                ? createSession(userId, dto, question)
                : requireOwnedSession(userId, dto.getSessionId());

        saveMessage(session.getSessionId(), userId, "user", question, null);
        List<GyAiMessage> history = loadHistory(session.getSessionId());
        List<ChatMessage> context = contextCompressManager.compressIfNeeded(history, KEEP_RECENT, null);

        List<RetrievedChunk> chunks = retrieve(userId, dto, session, question);
        List<ChatMessage> messages = buildMessages(context, question, chunks);
        String answer;
        try {
            answer = chatModel.chat(messages).aiMessage().text();
        } catch (Exception ex) {
            log.error("同步对话生成失败：sessionId={}，{}", session.getSessionId(), ex.getMessage(), ex);
            throw new ServiceException("回答生成失败：" + ex.getMessage());
        }
        saveMessage(session.getSessionId(), userId, "assistant", answer == null ? "" : answer.trim(),
                chunkMetaJson(chunks));
        touchSession(session.getSessionId());
        return answer == null ? "" : answer.trim();
    }

    /**
     * 流式发送消息（SSE）。
     * <p>
     * 会话归属校验、自动建会话、抢锁都在调用线程完成：越权与「正在回复中」能立刻反馈，
     * 不必等线程池调度。真正的耗时链路（检索 / 压缩 / 生成 / 落库）才交给异步线程。
     */
    @Override
    public SseEmitter chatStream(Long userId, ChatSendDto dto) {
        SseEmitter emitter = new SseEmitter(0L);
        String question = dto == null || dto.getContent() == null ? "" : dto.getContent().trim();
        if (question.isEmpty()) {
            finishWithError(emitter, "消息内容不能为空");
            return emitter;
        }

        GyAiSession session;
        try {
            session = dto.getSessionId() == null
                    ? createSession(userId, dto, question)
                    : requireOwnedSession(userId, dto.getSessionId());
        } catch (ServiceException ex) {
            finishWithError(emitter, ex.getMessage());
            return emitter;
        }

        Long sessionId = session.getSessionId();
        if (!chatLockManager.tryLock(sessionId)) {
            finishWithError(emitter, "当前会话正在回复中，请稍候");
            return emitter;
        }

        geekyanExecutor.execute(() -> runStream(emitter, session, question, dto));
        return emitter;
    }

    /**
     * 流式链路主体（异步线程内执行），异常统一转 error 事件，finally 必须解锁并关闭连接
     */
    private void runStream(SseEmitter emitter, GyAiSession session, String question, ChatSendDto dto) {
        Long sessionId = session.getSessionId();
        Long userId = session.getUserId();
        StringBuilder answer = new StringBuilder();
        try {
            send(emitter, "session", Collections.singletonMap("sessionId", sessionId));

            saveMessage(sessionId, userId, "user", question, null);
            List<GyAiMessage> history = loadHistory(sessionId);
            List<ChatMessage> context = contextCompressManager.compressIfNeeded(history, KEEP_RECENT,
                    () -> send(emitter, "summarize", Collections.singletonMap("message", "历史对话较长，已压缩为摘要")));

            List<RetrievedChunk> chunks = retrieve(userId, dto, session, question);
            String chunkJson = chunkMetaJson(chunks);
            if (!chunks.isEmpty()) {
                send(emitter, "retrieving", Collections.singletonMap("hitCount", chunks.size()));
            }

            List<ChatMessage> messages = buildMessages(context, question, chunks);
            final List<RetrievedChunk> finalChunks = chunks;
            final String finalChunkJson = chunkJson;
            CountDownLatch finished = new CountDownLatch(1);
            streamingChatModel.chat(messages, new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(String partialResponse) {
                    answer.append(partialResponse);
                    sendQuietly(emitter, "token", Collections.singletonMap("token", partialResponse));
                }

                @Override
                public void onCompleteResponse(ChatResponse completeResponse) {
                    try {
                        String text = completeResponse == null || completeResponse.aiMessage() == null
                                ? null : completeResponse.aiMessage().text();
                        String finalAnswer = text == null || text.isEmpty() ? answer.toString() : text;
                        GyAiMessage saved = saveMessage(sessionId, userId, "assistant", finalAnswer, finalChunkJson);
                        touchSession(sessionId);
                        Map<String, Object> done = new LinkedHashMap<>();
                        done.put("msgId", saved.getMsgId());
                        done.put("answer", finalAnswer);
                        done.put("references", chunkMeta(finalChunks));
                        send(emitter, "done", done);
                    } catch (Exception ex) {
                        log.error("回答落库或 done 事件推送失败：sessionId={}，{}", sessionId, ex.getMessage(), ex);
                        sendQuietly(emitter, "error", Collections.singletonMap("message", ex.getMessage()));
                    } finally {
                        finished.countDown();
                    }
                }

                @Override
                public void onError(Throwable error) {
                    try {
                        log.error("流式生成失败：sessionId={}，{}", sessionId, error.getMessage(), error);
                        sendQuietly(emitter, "error", Collections.singletonMap("message",
                                "回答生成失败：" + error.getMessage()));
                    } finally {
                        finished.countDown();
                    }
                }
            });
            if (!finished.await(STREAM_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("模型响应超时（" + STREAM_TIMEOUT_SECONDS + " 秒未返回完整回答）");
            }
        } catch (Exception ex) {
            log.error("流式对话异常：sessionId={}，{}", sessionId, ex.getMessage(), ex);
            sendQuietly(emitter, "error", Collections.singletonMap("message", ex.getMessage()));
        } finally {
            chatLockManager.unlock(sessionId);
            emitter.complete();
        }
    }

    @Override
    public List<SessionVo> listSessions(Long userId) {
        List<GyAiSession> sessions = sessionMapper.selectList(Wrappers.<GyAiSession>lambdaQuery()
                .eq(GyAiSession::getUserId, userId)
                .orderByDesc(GyAiSession::getUpdateTime));
        List<SessionVo> result = new ArrayList<>(sessions.size());
        for (GyAiSession session : sessions) {
            SessionVo vo = new SessionVo();
            vo.setSessionId(session.getSessionId());
            vo.setTitle(session.getTitle());
            vo.setSubjectId(session.getSubjectId());
            vo.setCreateTime(session.getCreateTime());
            result.add(vo);
        }
        return result;
    }

    @Override
    public List<GyAiMessage> listMessages(Long userId, Long sessionId) {
        GyAiSession session = sessionMapper.selectById(sessionId);
        if (session == null || !userId.equals(session.getUserId())) {
            return Collections.emptyList();
        }
        return loadHistory(sessionId);
    }

    @Override
    public void deleteSession(Long userId, Long sessionId) {
        GyAiSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("会话不存在");
        }
        if (!userId.equals(session.getUserId())) {
            throw new ServiceException("无权删除该会话");
        }
        messageMapper.delete(Wrappers.<GyAiMessage>lambdaQuery()
                .eq(GyAiMessage::getSessionId, sessionId));
        sessionMapper.deleteById(sessionId);
    }

    /**
     * RAG 检索：仅在本轮启用时执行；subjectId 取本轮入参（为空则不限定科目，避免多学科问题被科目过滤掉）
     */
    private List<RetrievedChunk> retrieve(Long userId, ChatSendDto dto, GyAiSession session, String question) {
        boolean ragEnabled = dto.getUseRag() == null
                ? Integer.valueOf(1).equals(session.getUseRag())
                : Boolean.TRUE.equals(dto.getUseRag());
        if (!ragEnabled) {
            return Collections.emptyList();
        }
        return qdrantVectorManager.search(userId, dto.getSubjectId(), question,
                RagConstants.RAG_TOP_K, RagConstants.RAG_SCORE_THRESHOLD);
    }

    /**
     * 组装最终消息：系统提示 + 压缩后的历史（去掉最后一条当前提问）+ 带知识片段的当前提问
     */
    private List<ChatMessage> buildMessages(List<ChatMessage> context, String question,
            List<RetrievedChunk> chunks) {
        List<ChatMessage> messages = new ArrayList<>(context.size() + 2);
        messages.add(SystemMessage.from(CHAT_SYSTEM_PROMPT));
        int last = context.isEmpty() ? -1 : context.size() - 1;
        for (int i = 0; i < last; i++) {
            messages.add(context.get(i));
        }
        messages.add(UserMessage.from(buildPrompt(question, chunks)));
        return messages;
    }

    /**
     * 拼装用户侧提示词：无片段时退化为纯提问，有片段时每片都带「文件 / 出处 / 相似度」
     */
    private String buildPrompt(String question, List<RetrievedChunk> chunks) {
        if (chunks.isEmpty()) {
            return question;
        }
        StringBuilder sb = new StringBuilder(1024);
        sb.append("【资料片段】\n");
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk chunk = chunks.get(i);
            double score = chunk.getScore() == null ? 0.0 : chunk.getScore();
            sb.append("片段").append(i + 1).append("：")
                    .append("文件=").append(nullToEmpty(chunk.getFileName()))
                    .append(" ｜ 出处=").append(nullToEmpty(chunk.getHeadingPath()))
                    .append(" ｜ 相似度=").append(String.format(Locale.ROOT, "%.4f", score))
                    .append('\n')
                    .append(nullToEmpty(chunk.getContent()))
                    .append("\n\n");
        }
        sb.append("【问题】\n").append(question).append("\n\n");
        sb.append("请只依据以上片段作答；若片段不足以回答，请直接输出「").append(NO_ANSWER_TEXT).append("」。");
        return sb.toString();
    }

    /**
     * 命中切片元信息（chunkId / fileName / headingPath / score），写入 retrieved_chunks_json
     */
    private List<Map<String, Object>> chunkMeta(List<RetrievedChunk> chunks) {
        List<Map<String, Object>> meta = new ArrayList<>(chunks.size());
        for (RetrievedChunk chunk : chunks) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("chunkId", chunk.getChunkId());
            item.put("fileName", chunk.getFileName());
            item.put("headingPath", chunk.getHeadingPath());
            item.put("score", chunk.getScore());
            meta.add(item);
        }
        return meta;
    }

    private String chunkMetaJson(List<RetrievedChunk> chunks) {
        return chunks.isEmpty() ? null : JSON.toJSONString(chunkMeta(chunks));
    }

    private GyAiSession createSession(Long userId, ChatSendDto dto, String question) {
        GyAiSession session = new GyAiSession();
        session.setUserId(userId);
        session.setSubjectId(dto.getSubjectId() == null ? DEFAULT_SUBJECT_ID : dto.getSubjectId());
        session.setSessionType(SESSION_TYPE_TUTOR);
        session.setTitle(question.length() <= TITLE_LIMIT ? question : question.substring(0, TITLE_LIMIT));
        session.setUseRag(Boolean.TRUE.equals(dto.getUseRag()) ? 1 : 0);
        session.setStatus(1);
        session.setCreateTime(new Date());
        session.setUpdateTime(new Date());
        sessionMapper.insert(session);
        return session;
    }

    /**
     * 会话归属校验：不存在或不属于当前用户一律拒绝，避免越权读取他人对话
     */
    private GyAiSession requireOwnedSession(Long userId, Long sessionId) {
        GyAiSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("会话不存在");
        }
        if (!userId.equals(session.getUserId())) {
            throw new ServiceException("无权访问该会话");
        }
        return session;
    }

    private List<GyAiMessage> loadHistory(Long sessionId) {
        return messageMapper.selectList(Wrappers.<GyAiMessage>lambdaQuery()
                .eq(GyAiMessage::getSessionId, sessionId)
                .orderByAsc(GyAiMessage::getMsgId));
    }

    private GyAiMessage saveMessage(Long sessionId, Long userId, String role, String content,
            String retrievedChunksJson) {
        GyAiMessage msg = new GyAiMessage();
        msg.setSessionId(sessionId);
        msg.setUserId(userId);
        msg.setRole(role);
        msg.setContent(content);
        msg.setRetrievedChunksJson(retrievedChunksJson);
        msg.setCreateTime(new Date());
        messageMapper.insert(msg);
        return msg;
    }

    /**
     * 刷新会话的更新时间，保证会话列表按最近活跃排序
     */
    private void touchSession(Long sessionId) {
        GyAiSession patch = new GyAiSession();
        patch.setSessionId(sessionId);
        patch.setUpdateTime(new Date());
        sessionMapper.updateById(patch);
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (Exception ex) {
            throw new IllegalStateException("SSE 推送失败：" + event, ex);
        }
    }

    /**
     * 错误事件专用：客户端已断开时推送必然失败，此处只做尽力而为，不覆盖原始异常
     */
    private void sendQuietly(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (Exception ignored) {
            log.debug("SSE 错误事件推送失败（客户端可能已断开）：{}", event);
        }
    }

    private void finishWithError(SseEmitter emitter, String message) {
        sendQuietly(emitter, "error", Collections.singletonMap("message", message));
        emitter.complete();
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}