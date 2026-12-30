package io.github.archtiger.nut.lock.core.spec.acquire;

/**
 * 锁定义缓存条目：实例与从声明类型解析出的锁参数类型。
 * <p>
 * 仅由 {@link LockDefinition} 返回，禁止越过 {@link LockDefinition} 直接操作缓存。
 *
 * @param <T>           锁定义类型
 * @param instance      锁定义实例，可为代理
 * @param parameterType 锁参数泛型 T 的运行时类型
 * @author LiXin
 * @since 2026/12/30
 */
public record LockDefinitionEntry<T extends LockDefinition<?>>(
        T instance,
        Class<?> parameterType
) {
}
