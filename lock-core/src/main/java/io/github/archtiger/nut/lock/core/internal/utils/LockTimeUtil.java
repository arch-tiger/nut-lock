package io.github.archtiger.nut.lock.core.internal.utils;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockProperties;

/**
 * 锁超时与过期时长的框架兜底解析工具：仅对 {@code <= 0} 的值回退 {@link LockConstant} 默认常量，
 * 与调用方传入的全局默认时长（如 Spring 配置）职责分开；时长单位统一为 {@link LockConstant#TIME_UNIT}。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public final class LockTimeUtil {

    private LockTimeUtil() {
    }

    /**
     * 取最终超时时长：非正数回退 {@link LockConstant#DEFAULT_TIMEOUT}。
     *
     * @param value 超时时长
     * @return 最终超时时长
     */
    public static long timeout(long value) {
        return value > 0 ? value : LockConstant.DEFAULT_TIMEOUT;
    }

    /**
     * 取最终超时时长：非正数时回退 {@link LockConstant#DEFAULT_TIMEOUT}。
     *
     * @param properties 锁属性
     * @return 最终超时时长
     */
    public static long timeout(LockProperties properties) {
        return timeout(properties.timeout());
    }

    /**
     * 取最终过期时长：非正数回退 {@link LockConstant#DEFAULT_EXPIRE}。
     *
     * @param value 过期时长
     * @return 最终过期时长
     */
    public static long expire(long value) {
        return value > 0 ? value : LockConstant.DEFAULT_EXPIRE;
    }

    /**
     * 取最终过期时长：非正数时回退 {@link LockConstant#DEFAULT_EXPIRE}。
     *
     * @param properties 锁属性
     * @return 最终过期时长
     */
    public static long expire(LockProperties properties) {
        return expire(properties.expire());
    }
}
