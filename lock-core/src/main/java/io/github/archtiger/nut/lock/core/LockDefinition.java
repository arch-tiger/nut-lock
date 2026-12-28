package io.github.archtiger.nut.lock.core;

/**
 * 一次加锁的定义。
 *
 * @param lockKey    锁的唯一标识
 * @param properties 锁的超时与过期属性
 */
public record LockDefinition(
        LockKey lockKey,
        LockProperties properties
) {
}
