package io.github.archtiger.nut.lock.core.model;

import java.util.Objects;

/**
 * 单把锁的计算产物：后端实际 key 与诊断描述，不含锁属性与锁实现对象。
 *
 * @param key      后端实际加锁使用的压缩 key
 * @param planText 获取阶段生成的锁方案文本（规格描述、namespace、片段与实际 key），供异常信息与日志使用
 * @author LiXin
 * @since 2026/12/30
 */
public record LockItem(
        String key,
        String planText
) {
    public LockItem {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(planText, "planText must not be null");
    }
}
