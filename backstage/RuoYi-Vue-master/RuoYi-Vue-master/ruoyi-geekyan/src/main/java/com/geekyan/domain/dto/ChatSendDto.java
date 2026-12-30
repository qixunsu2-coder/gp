package com.geekyan.domain.dto;

import lombok.Data;

/**
 * AI 对话发送入参
 */
@Data
public class ChatSendDto {

    /** 会话ID（为空则新建会话） */
    private Long sessionId;

    /** 用户发送的消息内容 */
    private String content;

    /** 科目ID（用于 RAG 检索范围过滤，可为空） */
    private Long subjectId;

    /** 是否启用知识库检索增强（为空则按会话的 useRag 设置） */
    private Boolean useRag;
}