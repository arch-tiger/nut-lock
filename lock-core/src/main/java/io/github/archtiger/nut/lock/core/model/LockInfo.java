package io.github.archtiger.nut.lock.core.model;

/**
 * 单锁计算产物：锁身份、后端实际 key 与最终生效属性，不含锁实现对象。
 *
 * @param identity        锁身份标识（namespace、原始片段与压缩摘要）
 * @param key             后端实际加锁使用的压缩 key
 * @param timeout         最终生效的获取超时时间（毫秒）
 * @param expire          最终生效的锁过期时间（毫秒）
 * @author LiXin
 * @since 2026/12/30
 */
public record LockInfo(
        LockIdentity identity,
        String key,
        long timeout,
        long expire
) {
}
