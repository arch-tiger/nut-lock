package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

/**
 * 基于 Curator 的释放层：校验全部持有后逆序释放，忽略单把失败。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorLockReleaser implements LockReleaser {

    @Override
    public void release(LockHandle handle) {
        CuratorLockHandle curatorHandle = (CuratorLockHandle) handle;
        if (!isHeldByCurrentThread(handle)) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + handle.identity());
        }
        try {
            curatorHandle.delegate().release();
        } catch (Exception e) {
            throw new IllegalStateException("Lock release failed: " + handle.identity(), e);
        }
    }

    @Override
    public boolean isHeldByCurrentThread(LockHandle handle) {
        CuratorLockHandle curatorHandle = (CuratorLockHandle) handle;
        return curatorHandle.mutexes().stream().allMatch(InterProcessMutex::isOwnedByCurrentThread);
    }
}
