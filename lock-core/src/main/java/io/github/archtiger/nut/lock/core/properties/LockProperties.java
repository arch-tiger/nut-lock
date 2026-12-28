package io.github.archtiger.nut.lock.core.properties;

import java.time.Duration;

/**
 * 分布式锁统一属性，适用于 Redis 与 ZooKeeper 后端。
 *
 * @param timeout 获取锁的超时时间，超时则获取失败
 * @param expire  锁的过期时间，到期强制释放；为 null 时由后端默认机制维持并兜底释放
 * @author LiXin
 * @since 2026/12/28
 */
public record LockProperties(
        Duration timeout,
        Duration expire
) {
}
