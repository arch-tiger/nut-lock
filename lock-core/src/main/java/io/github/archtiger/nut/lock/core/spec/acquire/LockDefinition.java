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
 * 注册以类型本身为原始类型与缓存 key（普通 Bean、CGLIB 与 JDK 代理统一取目标实现类），
 * 并把从该类型解析出的泛型 T 与实例一并缓存，避免代理类丢失泛型；
 * 实例不做 {@code type.cast}，条目实例以 {@link LockDefinition} 暴露、按本接口调用。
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
    static LockDefinitionEntry get(Class<?> type) {
        Objects.requireNonNull(type, "type must not be null");
        return LockDefinitionCache.get(type);
    }

    /**
     * 取已缓存的锁定义条目；未注册时抛 {@link IllegalStateException}，消息携带类型全限定名。
     */
    static LockDefinitionEntry getOrThrow(Class<?> type) {
        Objects.requireNonNull(type, "type must not be null");
        LockDefinitionEntry entry = LockDefinitionCache.get(type);
        if (entry == null) {
            throw new IllegalStateException("LockDefinition is not registered: " + type.getName());
        }
        return entry;
    }

    /**
     * 获取锁定义条目；未注册时解析类型泛型后调用工厂创建并缓存，已注册时抛异常。
     *
     * @param type    原始类型（具体实现类），同时作为缓存 key 与参数泛型解析依据
     * @param factory 实例工厂，返回容器 Bean 或新建实例
     * @throws IllegalStateException 类型的泛型 T 无法解析为具体 Class，或该类型已注册
     */
    static <T extends LockDefinition<?>> LockDefinitionEntry register(Class<T> type,
                                                                      Supplier<? extends T> factory) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(factory, "factory must not be null");
        return LockDefinitionCache.register(type, factory);
    }
}
