package io.github.archtiger.nut.lock.core.spec.release;

import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;

/**
 * 释放层 SPI：只负责释放执行层返回的锁凭据与持有状态判定。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface LockReleaser {

    /**
     * 释放当前线程持有的锁。
     *
     * @param handle 执行层返回的释放凭据
     * @throws IllegalMonitorStateException 当前线程未持有该锁
     */
    void release(LockHandle handle);

    /**
     * 当前线程是否仍持有该锁（联锁为全部持有）。
     *
     * @param handle 执行层返回的释放凭据
     * @return 持有返回 true
     */
    boolean isHeldByCurrentThread(LockHandle handle);
}
