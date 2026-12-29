package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer.Lease;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;

import java.util.List;

/**
 * 进程内锁句柄，委托 InMemoryLockAcquirer 实现释放与持有状态查询。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class InMemoryDistributedLock implements DistributedLock {

    private final InMemoryLockAcquirer acquirer;
    private final String identity;
    private final List<Lease> held;
    private final long fencingToken;

    InMemoryDistributedLock(InMemoryLockAcquirer acquirer, List<Lease> held, String identity, long fencingToken) {
        this.acquirer = acquirer;
        this.held = List.copyOf(held);
        this.identity = identity;
        this.fencingToken = fencingToken;
    }

    @Override
    public void unlock() {
        if (acquirer.release(held) != held.size()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + identity);
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return acquirer.isHeld(held);
    }

    @Override
    public String identity() {
        return identity;
    }

    @Override
    public long fencingToken() {
        return fencingToken;
    }
}
