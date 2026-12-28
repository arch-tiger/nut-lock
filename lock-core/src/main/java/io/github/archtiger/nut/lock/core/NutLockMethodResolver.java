package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Duration;
import java.util.Objects;

/**
 * 方法级注解解析器：按方法入参收集 {@link NutLock} / {@link NutLock.Item} 的锁定义、锁参数与属性，返回 {@link NutLockTemplate.Builder} 供调用方执行。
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
     * 按方法入参解析 {@link NutLock} / {@link NutLock.Item}，校验注解声明并组装加锁构建器。
     *
     * @param acquirer 后端获取锁 SPI
     * @param defaults 全局默认锁属性，timeout 非 null，expire 可为 null
     * @param method   声明 {@link NutLock} 的方法
     * @param args     方法实参，与形参顺序一致
     * @return 已收集锁定义、锁参数与属性的构建器，由调用方调用其 run / runWithoutResult 执行
     */
    public static NutLockTemplate.Builder resolve(LockAcquirer acquirer, LockProperties defaults,
                                                  Method method, Object[] args) {
        Objects.requireNonNull(acquirer, "acquirer must not be null");
        Objects.requireNonNull(defaults, "defaults must not be null");
        Objects.requireNonNull(defaults.timeout(), "defaults.timeout must not be null");
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(args, "args must not be null");

        NutLock annotation = method.getAnnotation(NutLock.class);
        if (annotation == null) {
            throw new IllegalStateException("@NutLock is missing on method " + method);
        }
        NutLock.Item[] items = annotation.value();
        if (items.length == 0) {
            throw new IllegalStateException("@NutLock requires at least one @NutLock.Item");
        }
        if (args.length != method.getParameterCount()) {
            throw new IllegalArgumentException("args length must match method parameter count: " + method);
        }
        NutLockTemplate.Builder builder = NutLockTemplate.with(acquirer)
                .properties(resolveProperties(annotation, defaults));
        for (NutLock.Item item : items) {
            addItem(builder, item, method, args);
        }
        return builder;
    }

    /**
     * 合并注解时长与全局默认值，注解值大于 0 时覆盖默认值。
     *
     * @param annotation 方法上的锁注解
     * @param defaults   全局默认锁属性
     * @return 最终锁属性
     */
    private static LockProperties resolveProperties(NutLock annotation, LockProperties defaults) {
        long timeout = annotation.timeout();
        long expire = annotation.expire();
        if (timeout < 0) {
            throw new IllegalArgumentException("timeout must not be negative: " + timeout);
        }
        if (expire < 0) {
            throw new IllegalArgumentException("expire must not be negative: " + expire);
        }
        return new LockProperties(
                timeout > 0 ? Duration.of(timeout, LockConstant.TIME_UNIT.toChronoUnit()) : defaults.timeout(),
                expire > 0 ? Duration.of(expire, LockConstant.TIME_UNIT.toChronoUnit()) : defaults.expire()
        );
    }

    /**
     * 解析单个锁项并加入加锁构建器。
     *
     * @param builder 加锁构建器
     * @param item    单个 {@link NutLock.Item} 声明
     * @param method  声明 {@link NutLock} 的方法
     * @param args    方法实参，与形参顺序一致
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addItem(NutLockTemplate.Builder builder, NutLock.Item item, Method method, Object[] args) {
        LockDefinition definition = resolveDefinition(item.definition());
        Object param = resolveParam(item.paramName(), method, args);
        builder.define(definition, param);
    }

    /**
     * 取已注册的锁定义实例，未注册时抛异常。
     *
     * @param type 锁定义类型
     * @return 已缓存的锁定义实例
     */
    private static LockDefinition<?> resolveDefinition(Class<? extends LockDefinition<?>> type) {
        Objects.requireNonNull(type, "definition type must not be null");
        LockDefinition<?> definition = LockDefinition.get(type);
        if (definition == null) {
            throw new IllegalStateException("LockDefinition is not registered: " + type.getName());
        }
        return definition;
    }

    /**
     * 按形参名从方法实参中定位锁参数对象。
     *
     * @param paramName 锁参数对应的方法形参名
     * @param method    声明 {@link NutLock} 的方法
     * @param args      方法实参，与形参顺序一致
     * @return 锁参数对象
     */
    private static Object resolveParam(String paramName, Method method, Object[] args) {
        StringUtil.requireNonBlank(paramName, "paramName must not be blank");
        Parameter[] parameters = method.getParameters();
        for (Parameter parameter : parameters) {
            if (!parameter.isNamePresent()) {
                throw new IllegalStateException("Method parameter names require -parameters: " + method);
            }
        }
        for (int i = 0; i < parameters.length; i++) {
            if (paramName.equals(parameters[i].getName())) {
                Object param = args[i];
                if (param == null) {
                    throw new IllegalArgumentException("Lock param must not be null: " + paramName);
                }
                return param;
            }
        }
        throw new IllegalArgumentException("Cannot find parameter '" + paramName + "' on method " + method);
    }
}
