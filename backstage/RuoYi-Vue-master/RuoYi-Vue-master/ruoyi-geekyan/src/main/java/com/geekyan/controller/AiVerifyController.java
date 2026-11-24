package com.geekyan.controller;

import com.ruoyi.common.annotation.Anonymous;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 大模型连通性验证接口（匿名访问，启动后无需登录即可确认装配结果）。
 */
@RestController
@RequestMapping("/geekyan/ai")
public class AiVerifyController extends BaseController {

    @Autowired
    private ChatModel chatModel;

    @Autowired
    private StreamingChatModel streamingChatModel;

    /**
     * 发送一条测试消息，验证 ChatModel Bean 装配与真实调用链路
     */
    @Anonymous
    @GetMapping("/verify")
    public AjaxResult verify() {
        long start = System.currentTimeMillis();
        try {
            String reply = chatModel.chat("连通性测试，请只回复四个字：连通正常");
            long costMs = System.currentTimeMillis() - start;

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("reply", reply);
            data.put("costMs", costMs);
            data.put("chatModelInstalled", true);
            data.put("streamingChatModelInstalled", streamingChatModel != null);
            return AjaxResult.success("大模型连通正常", data);
        } catch (Exception e) {
            logger.error("大模型连通性验证失败", e);
            return AjaxResult.error("大模型连通失败: " + e.getMessage());
        }
    }
}
