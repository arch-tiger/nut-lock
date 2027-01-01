package io.github.archtiger.nut.lock.core.internal;

import io.github.archtiger.nut.lock.core.internal.utils.CallerOrigin;
import io.github.archtiger.nut.lock.core.internal.utils.GenericTypes;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinitionEntry;
import org.jspecify.annotations.NonNull;

import java.lang.reflect.Type;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 按原始类型缓存 {@link LockDefinitionEntry} 的 ClassValue 缓存。
 * <p>
 * 仅服务 {@link LockDefinition}，禁止其他类越过 {@link LockDefinition} 直接操作本缓存。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class LockDefinitionCache {

    private static final class Holder {
        volatile LockDefinitionEntry ref;
        volatile String origin;
    }

    private static final ClassValue<Holder> CACHE = new ClassValue<>() {
        @Override
        protected Holder computeValue(@NonNull Class<?> type) {
            return new Holder();
        }
    };

    private LockDefinitionCache() {
    }

    /**
     * 取已注册的缓存条目；未注册时返回 null。
     */
    public static LockDefinitionEntry get(Class<?> type) {
        return CACHE.get(type).ref;
    }

    /**
     * 获取缓存条目；未注册时解析类型泛型后调用工厂创建、缓存。
     * <p>
     * 同一类型只允许注册一次，重复注册直接抛异常且不调用工厂。
     *
     * @throws IllegalStateException 类型的泛型 T 无法解析为具体 Class，或该类型已注册
     */
    public static <T extends LockDefinition<?>> LockDefinitionEntry register(Class<T> type,
                                                                             Supplier<? extends T> factory) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(factory, "factory must not be null");
        final Holder holder = CACHE.get(type);
        synchronized (holder) {
            if (holder.ref != null) {
                throw new IllegalStateException("LockDefinition is already registered: " + type.getName()
                        + " (first registered at " + holder.origin + ", duplicate at " + callerOrigin() + ")");
            }
            Class<?> parameterType = resolveParameterType(type);
            LockDefinition<?> created = Objects.requireNonNull(factory.get(), "factory returned null");
            LockDefinitionEntry entry = new LockDefinitionEntry(created, parameterType);
            holder.origin = callerOrigin();
            holder.ref = entry;
            return entry;
        }
    }

    /**
     * 取首个非框架缓存入口的调用点，用于重复注册诊断。
     */
    private static String callerOrigin() {
        return CallerOrigin.of(Thread.class, LockDefinitionCache.class, LockDefinition.class);
    }

    /**
     * 从类型解析锁参数泛型类型；无法解析为具体 Class 时抛异常。
     */
    private static Class<?> resolveParameterType(Class<?> declaredType) {
        Type[] arguments = GenericTypes.findArguments(declaredType, LockDefinition.class);
        Class<?> parameterType = arguments == null || arguments.length == 0
                ? null : GenericTypes.toClass(arguments[0]);
        if (parameterType == null) {
            throw new IllegalStateException("Cannot resolve LockDefinition parameter type: " + declaredType.getName());
        }
        return parameterType;
    }
}
