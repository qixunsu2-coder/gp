package com.geekyan.constant;

import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 自适应复习算法常量（艾宾浩斯遗忘曲线基础间隔）
 */
public final class ReviewConstants {

    private ReviewConstants() {
    }

    /**
     * 记忆强度等级对应的基础复习间隔（单位：天）
     * 答对则强度+1推进到下一档，答错则强度-1回退
     */
    public static final List<Long> BASE_INTERVAL_DAYS = List.of(1L, 2L, 4L, 7L, 15L, 30L);

    /** 记忆强度等级上限 */
    public static final int MAX_MEMORY_LEVEL = 5;

    /** 记忆强度等级下限 */
    public static final int MIN_MEMORY_LEVEL = 0;

    /** 间隔单位 */
    public static final ChronoUnit INTERVAL_UNIT = ChronoUnit.DAYS;
}
