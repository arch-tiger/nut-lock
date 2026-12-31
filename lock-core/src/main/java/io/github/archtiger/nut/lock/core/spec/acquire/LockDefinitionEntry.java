package io.github.archtiger.nut.lock.core.spec.acquire;

/**
 * 锁定义缓存条目：实例与从声明类型解析出的锁参数类型。
 * <p>
 * 实例以 {@link LockDefinition} 暴露、按接口调用，不要求是声明类型的子类：
 * JDK 代理 Bean 以目标实现类为声明类型注册时，实例仍可正常调用。
 * 仅由 {@link LockDefinition} 返回，禁止越过 {@link LockDefinition} 直接操作缓存。
 *
 * @param instance      锁定义实例，可为代理
 * @param parameterType 锁参数泛型 T 的运行时类型
 * @author LiXin
 * @since 2026/12/30
 */
public record LockDefinitionEntry(
        LockDefinition<?> instance,
        Class<?> parameterType
) {
}
