package io.github.archtiger.nut.lock.core.annotation;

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
     * 获取锁的超时时间（毫秒）；{@code > 0} 时优先于全局配置生效，{@code <= 0}（含缺省 0）视为未设置，
     * 依次由全局配置或框架默认时长兜底
     */
    long timeout() default 0;

    /**
     * 锁的过期时间（毫秒）；{@code > 0} 时优先于全局配置生效，{@code <= 0}（含缺省 0）视为未设置，
     * 依次由全局配置或框架默认时长兜底
     */
    long expire() default 0;
}
