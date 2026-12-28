package io.github.archtiger.nut.lock.core.properties;

/**
 * 一次加锁请求，后端消费的最小单元。
 *
 * @param lockKey    锁的唯一标识
 * @param properties 锁的超时与过期属性
 * @author LiXin
 * @since 2026/12/28
 */
public record LockRequest(
        LockKey lockKey,
        LockProperties properties
) {
}
