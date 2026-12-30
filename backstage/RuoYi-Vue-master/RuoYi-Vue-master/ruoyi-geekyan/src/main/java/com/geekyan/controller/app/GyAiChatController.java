package com.geekyan.controller.app;

import com.geekyan.domain.dto.ChatSendDto;
import com.geekyan.service.IGyAiChatService;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * C端：AI 对话接口（导学答疑、会话管理）。
 * <p>
 * 同时映射 {@code /app/ai/chat} 与 {@code /geekyan/chat}：前者是项目内 C 端既有约定（见 note.md），
 * 后者是设计清单里约定的对外路径，两个前缀指向同一处理器，避免前端联调时口径不一致。
 */
@RestController
@RequestMapping({"/app/ai/chat", "/geekyan/chat"})
public class GyAiChatController {

    @Autowired
    private IGyAiChatService chatService;

    /**
     * 发送消息（同步回答，非流式）
     */
    @PostMapping("/send")
    public AjaxResult send(@RequestBody ChatSendDto dto) {
        try {
            String answer = chatService.sendMessage(currentUserId(), dto);
            return AjaxResult.success(answer);
        } catch (ServiceException ex) {
            return AjaxResult.error(ex.getMessage());
        }
    }

    /**
     * 流式对话主入口：SSE 事件流（session / retrieving / summarize / token / done / error）
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody ChatSendDto dto) {
        return chatService.chatStream(currentUserId(), dto);
    }

    /**
     * 会话列表（按最近活跃倒序）
     */
    @GetMapping("/sessions")
    public AjaxResult sessions() {
        return AjaxResult.success(chatService.listSessions(currentUserId()));
    }

    /**
     * 会话消息历史（按时间正序）
     */
    @GetMapping("/session/{sessionId}/messages")
    public AjaxResult messages(@PathVariable Long sessionId) {
        return AjaxResult.success(chatService.listMessages(currentUserId(), sessionId));
    }

    /**
     * 删除会话及其消息
     */
    @DeleteMapping("/session/{sessionId}")
    public AjaxResult removeSession(@PathVariable Long sessionId) {
        try {
            chatService.deleteSession(currentUserId(), sessionId);
            return AjaxResult.success("已删除");
        } catch (ServiceException ex) {
            return AjaxResult.error(ex.getMessage());
        }
    }

    private Long currentUserId() {
        Long userId = SecurityUtils.getUserId();
        if (userId == null) {
            throw new ServiceException("登录状态已失效，请重新登录");
        }
        return userId;
    }
}