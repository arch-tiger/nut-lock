package io.github.archtiger.nut.lock.core.model;

import lombok.Builder;

import java.util.Objects;

/**
 * 单锁计算产物：锁身份、后端实际 key、最终生效属性与诊断描述，不含锁实现对象。
 *
 * @param identity   锁身份标识（namespace、原始片段与压缩摘要）
 * @param key        后端实际加锁使用的压缩 key
 * @param properties 最终生效的锁属性（timeout / expire，毫秒），已完成默认值解析，后端直接取用、不再二次回退
 * @param description 获取阶段生成的锁描述，供异常信息与日志使用
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockInfo(
        LockIdentity identity,
        String key,
        LockProperties properties,
        String description
) {
    public LockInfo {
        Objects.requireNonNull(identity, "identity must not be null");
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(properties, "properties must not be null");
        Objects.requireNonNull(description, "description must not be null");
    }
}
