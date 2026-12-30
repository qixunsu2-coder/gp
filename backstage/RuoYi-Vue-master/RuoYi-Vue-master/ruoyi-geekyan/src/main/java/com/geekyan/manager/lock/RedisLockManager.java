package com.geekyan.manager.lock;

import java.time.Duration;
import java.util.Collections;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * 基于 Redis 的分布式互斥锁，用于多实例部署下的任务串行化。
 * <p>
 * 加锁用 {@code SET key token NX EX ttl}（单条命令原子完成），
 * 解锁用 Lua 脚本比对 token 后删除，避免"锁已超时被别人抢走，自己却删掉别人锁"的误删。
 * <p>
 * 局限：不做自动续期（watchdog）。调用方需保证持有时间不超过 ttl，
 * 否则锁会提前释放。重向量化这类运维任务用 2 小时 ttl 足够。
 */
@Component
public class RedisLockManager {

    /** 比对 token 后再删除，保证只删自己持有的锁 */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 尝试加锁，不阻塞
     *
     * @param key        锁键
     * @param token      持有者标识（建议 UUID），解锁时校验
     * @param ttlSeconds 锁自动过期时间（秒），防止持有者宕机后死锁
     * @return true=加锁成功
     */
    public boolean tryLock(String key, String token, long ttlSeconds) {
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(key, token, Duration.ofSeconds(ttlSeconds));
        return Boolean.TRUE.equals(acquired);
    }

    /**
     * 释放锁，只有 token 匹配时才真正删除
     *
     * @return true=确实删除了自己的锁；false=锁已过期或已被他人持有
     */
    public boolean unlock(String key, String token) {
        Long deleted = stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(key), token);
        return deleted != null && deleted > 0;
    }

    /**
     * 查询锁当前是否被持有（仅用于观测，不参与互斥判断）
     */
    public boolean isLocked(String key) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(key));
    }
}