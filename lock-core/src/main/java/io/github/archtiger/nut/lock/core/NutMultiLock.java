package io.github.archtiger.nut.lock.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 *
 * @author : LiXin
 * @description : 这里填写类的作用描述
 * @date : 2026/12/28 00:11
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NutMultiLock {
}
