package io.github.archtiger.nut.lock.core.internal;

import io.github.archtiger.nut.lock.core.internal.type.GenericTypes;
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
     * 已注册时不调用工厂；同一类型全进程只有一个条目，工厂最多被调用一次。
     *
     * @throws IllegalStateException 类型的泛型 T 无法解析为具体 Class
     */
    public static <T extends LockDefinition<?>> LockDefinitionEntry register(Class<T> type,
                                                                             Supplier<? extends T> factory) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(factory, "factory must not be null");
        final Holder holder = CACHE.get(type);
        LockDefinitionEntry existing = holder.ref;
        if (existing != null) {
            return existing;
        }
        synchronized (holder) {
            LockDefinitionEntry current = holder.ref;
            if (current != null) {
                return current;
            }
            Class<?> parameterType = resolveParameterType(type);
            LockDefinition<?> created = Objects.requireNonNull(factory.get(), "factory returned null");
            LockDefinitionEntry entry = new LockDefinitionEntry(created, parameterType);
            holder.ref = entry;
            return entry;
        }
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
