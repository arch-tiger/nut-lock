package io.github.archtiger.nut.lock.core.spec;

import io.github.archtiger.nut.lock.core.internal.LockDefinitionCache;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 锁定义契约，提供业务对象对应的锁规格。
 * <p>
 * 实现类应为无状态单例，满足以下之一：
 * <ul>
 *   <li>提供 {@code public static final INSTANCE} 字段</li>
 *   <li>注册为 Spring Bean</li>
 *   <li>提供无参构造，由框架反射实例化</li>
 * </ul>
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
     * 取已缓存的锁定义实例；未注册时返回 null。
     */
    static <T extends LockDefinition<?>> T get(Class<T> type) {
        Objects.requireNonNull(type, "type must not be null");
        return type.cast(LockDefinitionCache.get(type));
    }

    /**
     * 获取锁定义实例；未注册时调用工厂创建并缓存。
     */
    static <T extends LockDefinition<?>> T register(Class<T> type, Supplier<? extends T> factory) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(factory, "factory must not be null");
        return type.cast(LockDefinitionCache.register(type, factory));
    }
}
