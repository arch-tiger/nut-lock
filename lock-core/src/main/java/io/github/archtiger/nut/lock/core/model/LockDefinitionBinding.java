package io.github.archtiger.nut.lock.core.model;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import lombok.Builder;

import java.util.Objects;

/**
 * 锁定义类型与锁实参的绑定：保存声明类型与对应实参，供计算阶段按类型取实例并校验实参。
 *
 * @param <T>            锁参数类型
 * @param definitionType 锁定义声明类型
 * @param param          锁参数对象
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockDefinitionBinding<T>(
        Class<? extends LockDefinition<T>> definitionType,
        T param
) {
    public LockDefinitionBinding {
        Objects.requireNonNull(definitionType, "definitionType must not be null");
        Objects.requireNonNull(param, "param must not be null");
    }
}
