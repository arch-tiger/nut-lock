package io.github.archtiger.nut.lock.core.internal.utils;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockProperties;

import java.time.Duration;

/**
 * 锁超时与过期时长的内部默认值解析工具，时长单位统一为 {@link LockConstant#TIME_UNIT}。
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
     * 取最终超时时长：为 null 或非正数时回退 {@link LockConstant#DEFAULT_TIMEOUT}。
     *
     * @param properties 锁属性
     * @return 最终超时时长
     */
    public static long timeout(LockProperties properties) {
        Duration timeout = properties.timeout();
        return timeout == null ? LockConstant.DEFAULT_TIMEOUT : timeout(timeout.toMillis());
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
     * 取最终过期时长：为 null 或非正数时回退 {@link LockConstant#DEFAULT_EXPIRE}。
     *
     * @param properties 锁属性
     * @return 最终过期时长
     */
    public static long expire(LockProperties properties) {
        Duration expire = properties.expire();
        return expire == null ? LockConstant.DEFAULT_EXPIRE : expire(expire.toMillis());
    }
}
