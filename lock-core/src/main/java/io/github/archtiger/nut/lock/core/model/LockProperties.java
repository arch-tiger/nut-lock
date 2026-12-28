package io.github.archtiger.nut.lock.core.model;

import java.time.Duration;

/**
 * 分布式锁统一属性，适用于 Redis 与 ZooKeeper 后端。
 *
 * @param timeout 获取锁的超时时间，超时则获取失败；为 null 时按默认超时时间处理
 * @param expire  锁的过期时间，到期强制释放；为 null 时按默认过期时间处理
 * @author LiXin
 * @since 2026/12/28
 */
public record LockProperties(
        Duration timeout,
        Duration expire
) {
}
