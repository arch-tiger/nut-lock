package io.github.archtiger.nut.lock.core.spec.acquire;

import io.github.archtiger.nut.lock.core.internal.LockDefinitionCache;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 锁定义契约，提供业务对象对应的锁规格。
 * <p>
 * 实现类应为无状态单例；使用前须通过 {@link #register} 注册，运行期由 {@link #get} 取用。
 * <p>
 * 注册与读取统一按实现类类型做 {@code type.cast}，缓存层不额外校验实例类型：Spring 容器注入的 Bean 即使被 CGLIB 代理，
 * 代理仍是目标实现类的子类，{@code type.cast} 成立，且缓存代理实例本身可保留依赖注入与增强，从而保证 Spring Bean
 * 正常注册与获取；JDK 接口代理不是目标类实例，此时须以接口类型作为类型参数与注解 definition 值。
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
     * 取已缓存的锁定义实例；未注册时抛 {@link IllegalStateException}，消息携带类型全限定名。
     */
    static <T extends LockDefinition<?>> T getOrThrow(Class<T> type) {
        Objects.requireNonNull(type, "type must not be null");
        T definition = type.cast(LockDefinitionCache.get(type));
        if (definition == null) {
            throw new IllegalStateException("LockDefinition is not registered: " + type.getName());
        }
        return definition;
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
