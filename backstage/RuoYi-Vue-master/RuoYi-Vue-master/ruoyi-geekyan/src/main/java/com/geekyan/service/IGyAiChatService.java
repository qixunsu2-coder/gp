package com.geekyan.service;

import com.geekyan.domain.dto.ChatSendDto;
import com.geekyan.domain.entity.GyAiMessage;
import com.geekyan.domain.vo.SessionVo;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 对话业务接口：编排 RAG 检索、智能体调用、会话持久化。
 */
public interface IGyAiChatService {

    /**
     * 同步发送消息并获取回答
     *
     * @param userId 用户ID
     * @param dto    对话入参（会话ID、消息内容）
     * @return 助手回答文本
     */
    String sendMessage(Long userId, ChatSendDto dto);

    /**
     * 流式发送消息（SSE）
     * <p>
     * 事件序列：session（返回会话ID）→ retrieving（可选，检索中）→ summarize（可选，历史被压缩）
     * → token（多次，逐字）→ done（完整回答落库完成）｜error（失败原因）
     *
     * @param userId 用户ID
     * @param dto    对话入参
     * @return SSE 发射器，由 Spring MVC 负责写出
     */
    SseEmitter chatStream(Long userId, ChatSendDto dto);

    /**
     * 查询用户的会话列表（按更新时间倒序）
     */
    List<SessionVo> listSessions(Long userId);

    /**
     * 查询指定会话的消息历史（越权返回空列表）
     */
    List<GyAiMessage> listMessages(Long userId, Long sessionId);

    /**
     * 删除会话及其消息（越权拦截）
     */
    void deleteSession(Long userId, Long sessionId);
}