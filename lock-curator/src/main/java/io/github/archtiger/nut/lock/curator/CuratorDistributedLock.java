package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.List;

/**
 * 基于 Curator InterProcessLock 的 DistributedLock 句柄实现；单锁与联锁统一委托 InterProcessLock
 * （InterProcessMultiLock 同样实现该接口）。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class CuratorDistributedLock extends AbstractDistributedLock {

    private final InterProcessLock delegate;
    private final List<InterProcessMutex> mutexes;

    public CuratorDistributedLock(InterProcessLock delegate, List<InterProcessMutex> mutexes, String identity) {
        super(identity);
        this.delegate = delegate;
        this.mutexes = mutexes;
    }

    @Override
    public void unlock() {
        if (!isHeldByCurrentThread()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + identity());
        }
        try {
            delegate.release();
        } catch (Exception e) {
            throw new IllegalStateException("Lock release failed: " + identity(), e);
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return mutexes.stream().allMatch(InterProcessMutex::isOwnedByCurrentThread);
    }
}
