package com.geekyan.service;

/**
 * AI 对话业务接口：编排 RAG 检索、智能体调用、会话持久化。
 */
public interface IGyAiChatService {

    /**
     * 同步发送消息并获取回答
     *
     * @param userId  用户ID
     * @param dto     对话入参（会话ID、消息内容）
     * @return 助手回答文本
     */
    String sendMessage(Long userId, com.geekyan.domain.dto.ChatSendDto dto);

    // TODO: 创建会话、查询会话列表/历史消息、流式回答（TokenStream 回调）
}
