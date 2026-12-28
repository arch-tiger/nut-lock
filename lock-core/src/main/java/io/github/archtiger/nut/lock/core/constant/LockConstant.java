package io.github.archtiger.nut.lock.core.constant;

import java.util.concurrent.TimeUnit;

/**
 * 锁相关全局常量。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public final class LockConstant {

    /**
     * 全局统一时间单位：毫秒；所有对外时长均按此单位解析与传递。
     */
    public static final TimeUnit TIME_UNIT = TimeUnit.MILLISECONDS;

    /**
     * 默认获取锁超时时间（{@link #TIME_UNIT}）；解析端与执行端取到的超时时间为 null 或 {@code <= 0} 时使用此默认值。
     */
    public static final long DEFAULT_TIMEOUT = 3_000L;

    /**
     * 默认锁过期时间（{@link #TIME_UNIT}）；解析端与执行端取到的过期时间为 null 或 {@code <= 0} 时使用此默认值。
     */
    public static final long DEFAULT_EXPIRE = 30_000L;

    private LockConstant() {
    }
}
