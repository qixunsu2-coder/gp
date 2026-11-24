package com.geekyan.controller.app;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C端：AI 对话接口（导学答疑、会话管理）。
 */
@RestController
@RequestMapping("/app/ai/chat")
public class GyAiChatController {

    /**
     * 发送消息（同步回答）
     */
    @PostMapping("/send")
    public AjaxResult send(Long sessionId, String content) {
        // TODO: 调用 IGyAiChatService 编排 RAG 检索 + 智能体回答
        return AjaxResult.success();
    }

    /**
     * 发送消息（SSE 流式回答）
     */
    @PostMapping("/stream")
    public Object stream(Long sessionId, String content) {
        // TODO: TokenStream + SseEmitter 流式输出
        return AjaxResult.success();
    }

    // TODO: 创建会话、会话列表、会话消息历史
}
