package com.geekyan.service.impl;

import com.geekyan.domain.dto.ChatSendDto;
import com.geekyan.service.IGyAiChatService;
import org.springframework.stereotype.Service;

/**
 * AI 对话业务实现。
 */
@Service
public class GyAiChatServiceImpl implements IGyAiChatService {

    @Override
    public String sendMessage(Long userId, ChatSendDto dto) {
        // TODO: 1.保存用户消息 2.RAG 检索知识库 3.调用 GeekYanAssistant 4.保存回答
        return "";
    }
}
