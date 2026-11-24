package com.geekyan.config;

import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 大模型连通性启动验证：RuoYiApplication 启动完成后自动调用一次 ChatModel，
 * 在控制台日志中直观确认 Bean 装配成功且模型可正常返回文本。
 * 可通过 geekyan.ai.verify-on-startup 配置开关（默认 false）。
 */
@Component
public class AiConnectivityRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AiConnectivityRunner.class);

    @Autowired
    private ChatModel chatModel;

    @Value("${geekyan.ai.verify-on-startup:false}")
    private boolean verifyOnStartup;

    @Override
    public void run(ApplicationArguments args) {
        if (!verifyOnStartup) {
            log.info("[LangChain4j] 启动连通性验证未开启（geekyan.ai.verify-on-startup=false），"
                    + "可通过 GET /geekyan/ai/verify 手动验证");
            return;
        }
        long start = System.currentTimeMillis();
        try {
            String reply = chatModel.chat("连通性测试，请只回复四个字：连通正常");
            log.info("[LangChain4j] 大模型连通性验证成功 | 模型回复: {} | 耗时: {}ms",
                    reply, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.error("[LangChain4j] 大模型连通性验证失败（不影响应用启动）: {}", e.getMessage(), e);
        }
    }
}
