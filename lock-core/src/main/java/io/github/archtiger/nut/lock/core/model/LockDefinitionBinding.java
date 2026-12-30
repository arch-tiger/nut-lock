package io.github.archtiger.nut.lock.core.model;

import io.github.archtiger.nut.lock.core.internal.type.LockDefinitionTypeCache;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import lombok.Builder;

import java.util.Objects;

/**
 * 锁定义与锁实参的绑定：保存单个锁定义实例与对应的方法实参，供后续计算 key 片段，尚未计算 key。
 *
 * @param definition 锁定义实例
 * @param param      锁参数对象，构造期按 definition 的泛型 T 强校验类型
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockDefinitionBinding(
        LockDefinition<?> definition,
        Object param
) {
    public LockDefinitionBinding {
        Objects.requireNonNull(definition, "definition must not be null");
        Objects.requireNonNull(param, "param must not be null");
        Class<?> expectedType = LockDefinitionTypeCache.parameterType(definition.getClass());
        if (!expectedType.isInstance(param)) {
            throw new IllegalArgumentException("Lock param type mismatch: expected " + expectedType.getName()
                    + " but got " + param.getClass().getName());
        }
    }
}
