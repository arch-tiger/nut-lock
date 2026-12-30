package io.github.archtiger.nut.lock.core.internal.type;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.util.HashMap;
import java.util.Map;

/**
 * 泛型实参解析工具：沿类与接口继承链定位指定接口的参数化位置，把类型变量映射成运行时真实类型。
 * <p>
 * 纯解析、无业务绑定：只负责把 {@link Type} 还原成能确定的运行时 {@link Class}；
 * 位于 {@code internal} 子包，module-info 不导出，仅供模块内使用。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public final class GenericTypes {

    /**
     * 递归替换的最大深度：类型变量链式绑定超过此深度即停止，防御环与超长桥接。
     */
    private static final int MAX_SUBSTITUTION_DEPTH = 16;

    private GenericTypes() {
    }

    /**
     * 沿 {@code type} 的类与接口继承链上溯，找到第一个参数化了 {@code target} 接口的位置，
     * 返回该接口的全部类型实参（已按绑定表替换变量）；找不到或 raw 裸用时返回 {@code null}。
     *
     * @param type   实现类（沿其继承链上溯）
     * @param target 要定位的参数化接口
     * @return 已替换变量的类型实参数组；未参数化或未找到时为 {@code null}
     */
    public static Type[] findArguments(Class<?> type, Class<?> target) {
        return search(type, target, Map.of());
    }

    /**
     * 把类型归一为运行时 Class：不是具体 {@link Class} 时返回 {@code null}，不做 {@code Object.class} 回退。
     *
     * @param type 待归一的任意类型
     * @return 能确定的运行时 Class，否则 {@code null}
     */
    public static Class<?> toClass(Type type) {
        return type instanceof Class<?> clazz ? clazz : null;
    }

    /**
     * 内部：DFS 沿接口与父类链上溯，定位 {@code target} 的参数化位置。
     * 每下探一层先用 {@link #extend} 累积当前层的类型变量绑定，命中时按绑定表替换全部实参。
     */
    private static Type[] search(Type current, Class<?> target, Map<TypeVariable<?>, Type> bindings) {
        Class<?> raw = rawClass(current);
        if (raw == null || raw == Object.class) {
            return null;
        }
        Map<TypeVariable<?>, Type> next = extend(bindings, raw, current);
        if (raw == target) {
            if (!(current instanceof ParameterizedType parameterized)) {
                return new Type[]{Object.class};
            }
            Type[] args = parameterized.getActualTypeArguments();
            Type[] resolved = new Type[args.length];
            for (int i = 0; i < args.length; i++) {
                resolved[i] = substitute(args[i], next);
            }
            return resolved;
        }
        for (Type face : raw.getGenericInterfaces()) {
            Type[] found = search(face, target, next);
            if (found != null) {
                return found;
            }
        }
        Type superclass = raw.getGenericSuperclass();
        return superclass == null ? null : search(superclass, target, next);
    }

    /**
     * 内部：取 {@link Type} 的原始 Class——Class 直返，参数化类型取其 rawType，其余返回 null。
     */
    private static Class<?> rawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterized
                && parameterized.getRawType() instanceof Class<?> clazz) {
            return clazz;
        }
        return null;
    }

    /**
     * 内部：把当前层的类型变量绑定累积进既有绑定表（putIfAbsent，已绑定的变量不被内层覆盖）。
     */
    private static Map<TypeVariable<?>, Type> extend(Map<TypeVariable<?>, Type> bindings,
                                                     Class<?> raw, Type current) {
        if (!(current instanceof ParameterizedType parameterized)) {
            return bindings;
        }
        TypeVariable<?>[] params = raw.getTypeParameters();
        Type[] args = parameterized.getActualTypeArguments();
        Map<TypeVariable<?>, Type> next = new HashMap<>(bindings);
        for (int i = 0; i < params.length && i < args.length; i++) {
            next.putIfAbsent(params[i], substitute(args[i], bindings));
        }
        return next;
    }

    /**
     * 内部：把类型变量沿绑定表链式替换成最终类型；遇到未绑定、自绑定或超过最大深度即停止。
     */
    private static Type substitute(Type type, Map<TypeVariable<?>, Type> bindings) {
        Type current = type;
        for (int i = 0; i < MAX_SUBSTITUTION_DEPTH && current instanceof TypeVariable<?> variable; i++) {
            Type bound = bindings.get(variable);
            if (bound == null || bound == current) {
                break;
            }
            current = bound;
        }
        return current;
    }
}
