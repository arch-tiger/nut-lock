package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;

/**
 * 基于 Redisson 的释放层：单锁与联锁统一委托 RLock（RedissonMultiLock 同样实现 RLock）。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class RedissonLockReleaser implements LockReleaser {

    @Override
    public void release(LockHandle handle) {
        ((RedissonLockHandle) handle).delegate().unlock();
    }

    @Override
    public boolean isHeldByCurrentThread(LockHandle handle) {
        return ((RedissonLockHandle) handle).delegate().isHeldByCurrentThread();
    }
}
