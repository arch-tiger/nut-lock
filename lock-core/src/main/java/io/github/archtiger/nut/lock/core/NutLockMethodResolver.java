package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.annotation.LockItem;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.internal.utils.MethodParamUtil;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 方法级注解解析器：按方法入参收集 {@link NutLock} / {@link LockItem} 的锁定义、锁参数与属性，返回 {@link NutLockTemplate.Builder} 供调用方执行。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class NutLockMethodResolver {

    /**
     * 私有构造器：本类为静态入口工具，不可实例化。
     */
    private NutLockMethodResolver() {
    }

    /**
     * 按方法入参解析 {@link NutLock} / {@link LockItem}，校验注解声明并组装加锁构建器。
     *
     * @param formatter 获取层 key 格式化器
     * @param executor  执行层 SPI
     * @param releaser  释放层 SPI
     * @param defaults  全局默认锁属性，timeout 与 expire 单位为毫秒，{@code <= 0} 回退全局常量
     * @param method    声明 {@link NutLock} 的方法
     * @param args      方法实参，与形参顺序一致
     * @return 已收集锁定义、锁参数与属性的构建器，由调用方调用其 run / runWithoutResult 执行
     */
    public static NutLockTemplate.Builder resolve(LockKeyFormatter formatter, LockExecutor executor,
                                                  LockReleaser releaser, LockProperties defaults,
                                                  Method method, Object[] args) {
        Objects.requireNonNull(formatter, "formatter must not be null");
        Objects.requireNonNull(executor, "executor must not be null");
        Objects.requireNonNull(releaser, "releaser must not be null");
        Objects.requireNonNull(defaults, "defaults must not be null");
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(args, "args must not be null");

        NutLock annotation = method.getAnnotation(NutLock.class);
        if (annotation == null) {
            throw new IllegalStateException("@NutLock is missing on method " + method);
        }
        LockItem[] items = annotation.value();
        if (items.length == 0) {
            throw new IllegalStateException("@NutLock requires at least one @LockItem");
        }
        if (args.length != method.getParameterCount()) {
            throw new IllegalArgumentException("args length must match method parameter count: " + method);
        }
        List<Object> params = MethodParamUtil.resolveAll(
                Arrays.stream(items).map(LockItem::paramName).toList(), method, args);
        NutLockTemplate.PropertiesStep step = addItem(NutLockTemplate.with(formatter, executor, releaser), items[0], params.get(0));
        for (int i = 1; i < items.length; i++) {
            step = addItem(step, items[i], params.get(i));
        }
        return step.properties(resolveProperties(annotation, defaults));
    }

    /**
     * 合并注解时长与全局默认值，注解值大于 0 时覆盖默认值，否则回退全局默认时长。
     *
     * @param annotation 方法上的锁注解
     * @param defaults   全局默认锁属性
     * @return 最终锁属性
     */
    private static LockProperties resolveProperties(NutLock annotation, LockProperties defaults) {
        long timeout = annotation.timeout() > 0 ? annotation.timeout() : LockTimeUtil.timeout(defaults);
        long expire = annotation.expire() > 0 ? annotation.expire() : LockTimeUtil.expire(defaults);
        return new LockProperties(timeout, expire);
    }

    /**
     * 解析单个锁项并加入加锁构建器。
     *
     * @param step  当前定义步骤
     * @param item  单个 {@link LockItem} 声明
     * @param param 已按 {@code item.paramName} 定位好的锁参数对象
     * @return 属性步骤
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static NutLockTemplate.PropertiesStep addItem(NutLockTemplate.DefineStep step,
                                                          LockItem item, Object param) {
        LockDefinition definition = LockDefinition.getOrThrow(item.definition());
        return step.define(definition, param);
    }
}
