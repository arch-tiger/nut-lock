package io.github.archtiger.nut.lock.core.internal.type;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.jspecify.annotations.NonNull;

import java.lang.reflect.Type;
import java.util.Optional;

/**
 * 锁定义参数类型缓存：按锁定义实现类 ClassValue 缓存 {@link LockDefinition} 的 T 运行时类型。
 * <p>
 * T 无法确定为具体 Class 时报错，不做 {@code Object.class} 回退；位于 {@code internal} 子包，module-info 不导出。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public final class LockDefinitionTypeCache {

    private static final ClassValue<Optional<Class<?>>> CACHE = new ClassValue<>() {
        @Override
        protected Optional<Class<?>> computeValue(@NonNull Class<?> type) {
            Type[] arguments = GenericTypes.findArguments(type, LockDefinition.class);
            return arguments == null || arguments.length == 0
                    ? Optional.empty() : Optional.ofNullable(GenericTypes.toClass(arguments[0]));
        }
    };

    private LockDefinitionTypeCache() {
    }

    /**
     * 取锁定义实现类的 T 运行时类型；无法解析为具体 Class 时抛 {@link IllegalStateException}。
     *
     * @param definitionType 锁定义实现类或接口
     * @return T 的运行时类型
     */
    public static Class<?> parameterType(Class<?> definitionType) {
        return CACHE.get(definitionType).orElseThrow(() ->
                new IllegalStateException("Cannot resolve LockDefinition parameter type: " + definitionType.getName()));
    }
}
