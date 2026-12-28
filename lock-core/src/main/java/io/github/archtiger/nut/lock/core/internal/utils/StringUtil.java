package io.github.archtiger.nut.lock.core.internal.utils;

import java.util.Objects;

/**
 * 锁相关字符串参数的内部校验工具。
 *
 * @author LiXin
 * @date 2026/12/28
 */
public final class StringUtil {
    private StringUtil() {
    }

    /**
     * 校验字符串非 null 且非空白，否则中断调用。
     *
     * @param value 待校验字符串
     * @param name  参数名，用于异常信息
     */
    public static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be empty or blank");
        }
    }
}
