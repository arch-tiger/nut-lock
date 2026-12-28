package io.github.archtiger.nut.lock.core.model;

/**
 * 分布式锁的身份标识：namespace 与 key 拼接后才是完整的 Redis key。
 *
 * @param namespace 锁命名空间，用于隔离不同业务域
 * @param key       命名空间内的锁键，由 KeyCalculator 产出
 * @author LiXin
 * @since 2026/12/28
 */
public record LockIdentity(
        String namespace,
        String key
) {
}
