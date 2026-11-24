package com.geekyan.manager.ai;

import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * 学习智能体工具集：供 GeekYanAssistant 在推理过程中调用。
 */
@Component
public class StudyAgentTools {

    /**
     * 检索知识库片段（RAG 召回）
     */
    @Tool("根据问题检索知识库中相关的学习资料片段")
    public String searchKnowledgeBase(String question) {
        // TODO: 调用 manager/rag 的向量检索，拼接命中文本
        return "";
    }

    /**
     * 查询用户当前学情（三级学情：掌握/薄弱/未学）
     */
    @Tool("查询指定用户在各科目的学习掌握情况")
    public String queryStudyProfile(Long userId, String subjectCode) {
        // TODO: 调用学情统计服务，返回结构化摘要
        return "";
    }

    // TODO: 生成练习题、创建复习计划等工具方法
}
