package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.spec.LockDefinition;

import java.lang.annotation.*;

/**
 * 方法级分布式锁注解，通过锁项数组声明单锁或联锁。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NutLock {
    /**
     * 锁项数组，声明顺序即获取顺序
     */
    Item[] value();

    /**
     * 获取锁的超时时间（毫秒），缺省 0 表示使用全局默认
     */
    long timeout() default 0;

    /**
     * 锁的过期时间（毫秒），缺省 0 表示使用全局默认过期时间
     */
    long expire() default 0;

    /**
     * 单个锁项声明，指定锁定义类型与锁参数对象的方法入参名。
     */
    @Documented
    @Retention(RetentionPolicy.RUNTIME)
    @interface Item {
        /**
         * 锁定义类型，提供锁规格（含 namespace 与锁键计算规则）
         */
        Class<? extends LockDefinition<?>> definition();

        /**
         * 传给锁键计算器的参数定位表达式：纯数字（形参索引，如 "0"）或合法 Java 标识符（形参名，如 "orderId"）；
         * 同一方法内所有锁项的定位风格必须统一，不允许混用索引与形参名。
         */
        String paramName();
    }
}
