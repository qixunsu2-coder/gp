package com.geekyan.manager.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级对话锁：同一会话在同一时刻只允许一个回答在生成。
 * <p>
 * 与 {@link com.geekyan.manager.lock.RedisLockManager} 的区别：那把锁面向知识库运维任务（长耗时、key 由调用方拼），
 * 这把锁面向用户对话（短耗时、按 sessionId 自动拼 key），故单独封装，避免把会话语义混进运维锁。
 * <p>
 * 解锁不用裸 {@code DEL}：TTL 只有 120 秒，一次慢生成就可能让锁先过期并被另一个请求抢走，
 * 此时若裸删就会把别人的锁删掉。这里沿用「本地记住 token + Lua 比对后删除」，
 * 锁已过期时删除动作自动失效，只会打一条 debug 日志。
 */
@Component
public class ChatLockManager {

    private static final Logger log = LoggerFactory.getLogger(ChatLockManager.class);

    /** 锁键前缀，与知识库运维锁的 key 空间区分开 */
    private static final String LOCK_PREFIX = "gy:chat:lock:";

    /** 锁自动过期秒数：检索 + 生成 + 落库的正常上限，超时自动释放，防止持有者宕机后死锁 */
    private static final long LOCK_TTL_SECONDS = 120L;

    /** 比对 token 后再删除，保证只删自己持有的锁 */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /** 本实例持有的锁 token（sessionId -> token），解锁时用于比对，避免误删他人锁 */
    private final Map<Long, String> heldTokens = new ConcurrentHashMap<>();

    /**
     * 尝试获取会话锁，不阻塞
     *
     * @param sessionId 会话ID
     * @return true=获取成功；false=该会话正在回复中
     */
    public boolean tryLock(Long sessionId) {
        if (sessionId == null) {
            return false;
        }
        String token = UUID.randomUUID().toString();
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(LOCK_PREFIX + sessionId, token, Duration.ofSeconds(LOCK_TTL_SECONDS));
        if (Boolean.TRUE.equals(acquired)) {
            heldTokens.put(sessionId, token);
            return true;
        }
        return false;
    }

    /**
     * 释放会话锁；锁已过期或已被他人持有时不执行删除
     *
     * @param sessionId 会话ID
     */
    public void unlock(Long sessionId) {
        if (sessionId == null) {
            return;
        }
        String token = heldTokens.remove(sessionId);
        if (token == null) {
            return;
        }
        Long deleted = stringRedisTemplate.execute(UNLOCK_SCRIPT,
                Collections.singletonList(LOCK_PREFIX + sessionId), token);
        if (deleted == null || deleted <= 0) {
            log.debug("会话锁已过期或已被他人持有，跳过删除：sessionId={}", sessionId);
        }
    }
}