package io.github.archtiger.nut.lock.core.model;

import lombok.Builder;

import java.util.List;
import java.util.Objects;

/**
 * 加锁请求：注解解析出的锁定义绑定与属性，纯数据，不含锁实现与编排对象。
 *
 * @param bindings   按声明顺序的锁定义绑定列表，至少一项
 * @param properties 注解解析后的锁属性，缺省时长仍由计算阶段回退全局默认
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockRequest(
        List<LockDefinitionBinding<?>> bindings,
        LockProperties properties
) {
    public LockRequest {
        Objects.requireNonNull(bindings, "bindings must not be null");
        if (bindings.isEmpty()) {
            throw new IllegalArgumentException("bindings must not be empty");
        }
        bindings = List.copyOf(bindings);
        Objects.requireNonNull(properties, "properties must not be null");
    }
}
