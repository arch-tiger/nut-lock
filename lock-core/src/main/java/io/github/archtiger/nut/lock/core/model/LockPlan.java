package io.github.archtiger.nut.lock.core.model;

import lombok.Builder;

import java.util.List;
import java.util.Objects;

/**
 * 方法注解解析结果：按声明顺序收集的锁定义绑定与最终生效的锁属性，纯数据，不含锁实现与编排对象。
 *
 * @param bindings   按声明顺序的锁定义绑定列表，至少一项
 * @param properties 最终生效的锁属性
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockPlan(
        List<LockDefinitionBinding> bindings,
        LockProperties properties
) {
    public LockPlan {
        Objects.requireNonNull(bindings, "bindings must not be null");
        if (bindings.isEmpty()) {
            throw new IllegalArgumentException("bindings must not be empty");
        }
        bindings = List.copyOf(bindings);
        Objects.requireNonNull(properties, "properties must not be null");
    }
}
