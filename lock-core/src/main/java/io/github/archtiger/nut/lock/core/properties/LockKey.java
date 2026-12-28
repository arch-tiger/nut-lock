package io.github.archtiger.nut.lock.core.properties;

/**
 * 分布式锁的唯一标识。
 *
 * @param namespace 锁命名空间，用于隔离不同业务域
 * @param key       命名空间内的锁键
 * @author LiXin
 * @since 2026/12/28
 */
public record LockKey(
        String namespace,
        String key
) {
}
