package io.github.archtiger.nut.lock.core.model;

import lombok.Builder;

/**
 * 分布式锁统一属性，适用于 Redis 与 ZooKeeper 后端，时长单位毫秒。
 *
 * @param timeout         获取锁的超时时间，超时则获取失败；{@code <= 0} 时按默认超时时间处理
 * @param expire          锁的过期时间，到期强制释放；{@code <= 0} 时按默认过期时间处理
 * @param fencingEnabled   是否启用 fencing token，默认 false；启用时后端分配单调递增 token
 * @author LiXin
 * @since 2026/12/28
 */
@Builder
public record LockProperties(
        long timeout,
        long expire,
        boolean fencingEnabled
) {
    /**
     * 默认不启用 fencing token。
     */
    public LockProperties(long timeout, long expire) {
        this(timeout, expire, false);
    }
}
