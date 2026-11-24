package com.geekyan.manager.ai;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * 极研 AI 学习助手智能体（LangChain4j AiServices 动态代理接口）。
 * 通过 LangChain4jConfig 中注册的 AiServices 绑定 ChatModel 与 StudyAgentTools。
 */
public interface GeekYanAssistant {

    /**
     * 基础对话（AI 导学答疑）
     */
    @SystemMessage("""
            你是极研AI学习助手，专注于为考研/学习者提供知识点讲解与答疑。
            回答需简洁准确，必要时结合知识库上下文进行说明。
            """)
    String chat(@UserMessage String message);

    // TODO: 带 @MemoryId 的多轮会话接口、流式 TokenStream 接口
}
