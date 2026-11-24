package com.geekyan.controller.app;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * C端：复习计划与练习接口（自适应复习、错题练习提交）。
 */
@RestController
@RequestMapping("/app/review")
public class GyReviewController {

    /**
     * 今日待复习列表
     */
    @GetMapping("/today")
    public AjaxResult today() {
        // TODO: 按艾宾浩斯间隔数组计算今日到期复习项
        return AjaxResult.success();
    }

    /**
     * 提交练习结果
     */
    @PostMapping("/practice/submit")
    public AjaxResult submitPractice() {
        // TODO: 调用 IGyReviewService 更新记忆强度与下次复习时间
        return AjaxResult.success();
    }

    // TODO: 生成练习题、学情三级分布查询
}
