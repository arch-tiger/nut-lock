package io.github.archtiger.nut.lock.core.spec.acquire;

import io.github.archtiger.nut.lock.core.internal.LockDefinitionCache;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 锁定义契约，提供业务对象对应的锁规格。
 * <p>
 * 实现类应为无状态单例；使用前须通过 {@link #register} 注册，运行期由 {@link #get} 取用。
 * 本接口是锁定义缓存的唯一入口，禁止其他类越过本接口直接操作 {@link LockDefinitionCache}。
 * <p>
 * 注册与读取统一按声明类型做 {@code type.cast}，并把声明类型解析出的泛型 T 与实例一并缓存，避免代理类丢失泛型：
 * CGLIB 代理以目标实现类为声明类型，JDK 接口代理以带泛型的接口为声明类型，缓存代理实例本身保留依赖注入与增强。
 *
 * @param <T> 锁键计算所依据的业务对象类型
 * @author LiXin
 * @since 2026/12/28
 */
public interface LockDefinition<T> {
    /**
     * 返回该锁定义提供的锁规格，包含命名空间与锁键计算策略。
     */
    LockSpec<T> spec();

    /**
     * 取已缓存的锁定义条目；未注册时返回 null。
     */
    @SuppressWarnings("unchecked")
    static <T extends LockDefinition<?>> LockDefinitionEntry<T> get(Class<T> type) {
        Objects.requireNonNull(type, "type must not be null");
        return (LockDefinitionEntry<T>) LockDefinitionCache.get(type);
    }

    /**
     * 取已缓存的锁定义条目；未注册时抛 {@link IllegalStateException}，消息携带类型全限定名。
     */
    static <T extends LockDefinition<?>> LockDefinitionEntry<T> getOrThrow(Class<T> type) {
        Objects.requireNonNull(type, "type must not be null");
        LockDefinitionEntry<T> entry = get(type);
        if (entry == null) {
            throw new IllegalStateException("LockDefinition is not registered: " + type.getName());
        }
        return entry;
    }

    /**
     * 取已注册锁定义的参数泛型 T，供调用方做实参类型校验；未注册时抛 {@link IllegalStateException}。
     */
    static Class<?> parameterType(Class<?> type) {
        Objects.requireNonNull(type, "type must not be null");
        LockDefinitionEntry<?> entry = LockDefinitionCache.get(type);
        if (entry == null) {
            throw new IllegalStateException("LockDefinition is not registered: " + type.getName());
        }
        return entry.parameterType();
    }

    /**
     * 获取锁定义条目；未注册时校验声明类型泛型可解析后调用工厂创建并缓存。
     */
    static <T extends LockDefinition<?>> LockDefinitionEntry<T> register(Class<T> type, Supplier<? extends T> factory) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(factory, "factory must not be null");
        return LockDefinitionCache.register(type, factory);
    }
}
