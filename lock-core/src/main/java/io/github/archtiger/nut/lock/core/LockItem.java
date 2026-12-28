package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.spec.LockDefinition;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * 单个锁项声明，指定锁定义枚举类型与锁参数对象的方法入参名。
 *
 * @author LiXin
 * @date 2026/12/28
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
public @interface LockItem {
    /**
     * 锁定义枚举类型，包含 namespace 与 key 计算规则
     */
    Class<? extends LockDefinition<?>> definition();

    /**
     * 传给锁键计算器的参数名，对应方法入参
     */
    String paramName();
}
