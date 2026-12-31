package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.annotation.Item;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.internal.utils.MethodParamUtil;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 方法级注解解析器：按方法入参收集 {@link NutLock} / {@link Item} 的锁定义、锁参数与属性，产出 {@link LockRequest} 纯数据。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class NutLockMethodResolver {

    private NutLockMethodResolver() {
    }

    /**
     * 按方法入参解析 {@link NutLock} / {@link Item}，校验注解声明并组装锁方案。
     *
     * @param defaults 全局默认锁属性，timeout 与 expire 单位为毫秒，{@code <= 0} 回退框架默认常量
     * @param method   声明 {@link NutLock} 的方法
     * @param args     方法实参，与形参顺序一致
     * @return 已收集锁项与最终属性的锁方案，由调用方自行组装 NutLockTemplate 执行
     */
    public static LockRequest resolve(LockProperties defaults, Method method, Object[] args) {
        Objects.requireNonNull(defaults, "defaults must not be null");
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(args, "args must not be null");

        NutLock annotation = method.getAnnotation(NutLock.class);
        if (annotation == null) {
            throw new IllegalStateException("@NutLock is missing on method " + method);
        }
        return resolve(annotation, defaults, method, args);
    }

    /**
     * 按指定注解解析 {@link NutLock} / {@link Item} 与方法入参，供切面传入按类层级确定的注解。
     *
     * @param annotation 已确定的 {@link NutLock} 注解
     * @param defaults   全局默认锁属性，timeout 与 expire 单位为毫秒，{@code <= 0} 回退全局常量
     * @param method     声明 {@link NutLock} 的方法
     * @param args       方法实参，与形参顺序一致
     * @return 已收集锁项与最终属性的锁方案，由调用方自行组装 NutLockTemplate 执行
     */
    public static LockRequest resolve(NutLock annotation, LockProperties defaults, Method method, Object[] args) {
        Objects.requireNonNull(annotation, "annotation must not be null");
        Objects.requireNonNull(defaults, "defaults must not be null");
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(args, "args must not be null");
        Item[] items = annotation.value();
        if (items.length == 0) {
            throw new IllegalStateException("@NutLock requires at least one @LockItem");
        }
        if (args.length != method.getParameterCount()) {
            throw new IllegalArgumentException("args length must match method parameter count: " + method);
        }
        List<Object> params = MethodParamUtil.resolveAll(
                Arrays.stream(items).map(Item::paramName).toList(), method, args);
        List<LockDefinitionBinding<?>> bindings = new ArrayList<>(items.length);
        for (int i = 0; i < items.length; i++) {
            bindings.add(binding(items[i].definition(), params.get(i)));
        }
        return LockRequest.builder()
                .bindings(bindings)
                .properties(resolveProperties(annotation, defaults))
                .build();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static LockDefinitionBinding<?> binding(Class<? extends LockDefinition<?>> definitionType, Object param) {
        return new LockDefinitionBinding(definitionType, param);
    }

    /**
     * 按「注解 > defaults > 框架默认常量」解析最终时长：注解 {@code > 0} 取注解，否则 defaults {@code > 0} 取 defaults，
     * 两者均 {@code <= 0} 回退 {@code LockConstant.DEFAULT_TIMEOUT} / {@code LockConstant.DEFAULT_EXPIRE}。
     *
     * @param annotation 方法上的锁注解
     * @param defaults   全局默认锁属性
     * @return 最终锁属性
     */
    private static LockProperties resolveProperties(NutLock annotation, LockProperties defaults) {
        long timeout = annotation.timeout() > 0 ? annotation.timeout() : LockTimeUtil.timeout(defaults);
        long expire = annotation.expire() > 0 ? annotation.expire() : LockTimeUtil.expire(defaults);
        return LockProperties.builder()
                .timeout(timeout)
                .expire(expire)
                .build();
    }
}
