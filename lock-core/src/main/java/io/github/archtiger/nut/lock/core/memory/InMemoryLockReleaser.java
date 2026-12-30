package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;

/**
 * 进程内锁释放层：委托 InMemoryLockExecutor 逆序释放租期并判定持有状态。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class InMemoryLockReleaser implements LockReleaser {

    @Override
    public void release(LockHandle handle) {
        InMemoryLockHandle memoryHandle = (InMemoryLockHandle) handle;
        if (memoryHandle.executor().release(memoryHandle.held()) != memoryHandle.held().size()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + handle.identity());
        }
    }

    @Override
    public boolean isHeldByCurrentThread(LockHandle handle) {
        InMemoryLockHandle memoryHandle = (InMemoryLockHandle) handle;
        return memoryHandle.executor().isHeld(memoryHandle.held());
    }
}
