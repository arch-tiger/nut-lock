package io.github.archtiger.nut.lock.core.internal;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.jspecify.annotations.NonNull;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 基于 ClassValue 的锁定义实例缓存，按类型保证全进程唯一实例。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class LockDefinitionCache {
    private static final class Holder {
        volatile LockDefinition<?> ref;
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
     * 取已缓存的锁定义实例；未注册时返回 null。
     */
    public static LockDefinition<?> get(Class<?> type) {
        return CACHE.get(type).ref;
    }

    /**
     * 获取锁定义实例；未注册时调用工厂创建并缓存。
     * <p>
     * 已注册时不调用工厂；同一类型全进程只有一个锁定义实例，工厂最多被调用一次。
     */
    public static LockDefinition<?> register(Class<?> type, Supplier<? extends LockDefinition<?>> factory) {
        final Holder holder = CACHE.get(type);
        // 快路径：volatile 读，已有实例直接复用
        final LockDefinition<?> existing = holder.ref;
        if (existing != null) {
            return existing;
        }
        // 慢路径：以槽位对象为锁做双检，确保工厂只被调用一次
        synchronized (holder) {
            LockDefinition<?> current = holder.ref;
            if (current != null) {
                return current;
            }
            LockDefinition<?> created = Objects.requireNonNull(factory.get(), "factory returned null");
            holder.ref = created;
            return created;
        }
    }
}
