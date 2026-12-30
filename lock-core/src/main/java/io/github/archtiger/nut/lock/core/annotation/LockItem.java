package io.github.archtiger.nut.lock.core.annotation;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;

import java.lang.annotation.*;

/**
 * 单个锁项声明，指定锁定义类型与锁参数对象的方法入参名。
 *
 * @author LiXin
 * @since 2026/12/29
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
public @interface LockItem {
    /**
     * 锁定义类型，提供锁规格（含 namespace 与锁键计算规则）
     */
    Class<? extends LockDefinition<?>> definition();

    /**
     * 传给锁键计算器的参数定位：形参名（需 -parameters）或纯数字形参索引
     */
    String paramName();
}
