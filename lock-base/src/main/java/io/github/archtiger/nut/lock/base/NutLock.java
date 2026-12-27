package io.github.archtiger.nut.lock.base;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级分布式锁注解。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NutLock {
    /**
     * 锁命名空间，用于隔离不同业务域
     */
    String namespace();

    /**
     * 锁键，用于定位同一把锁
     */
    String key();

    /**
     * 获取锁的超时时间（毫秒），缺省 0 表示使用全局默认
     */
    long timeout() default 0;

    /**
     * 锁的过期时间（毫秒），缺省 0 表示由后端默认机制维持并兜底释放
     */
    long expire() default 0;

    /**
     * 是否启用分布式锁联锁，缺省 false 表示单锁
     */
    boolean multiLock() default false;
}
