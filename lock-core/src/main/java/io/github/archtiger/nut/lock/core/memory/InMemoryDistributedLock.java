package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor.Lease;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;

import java.util.List;
import java.util.function.Supplier;

/**
 * 进程内分布式锁：lock 时获取租期，unlock 时逆序释放并校验全部成功。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class InMemoryDistributedLock extends AbstractDistributedLock {

    private final InMemoryLockExecutor executor;
    private final Supplier<List<Lease>> acquireAction;
    private volatile List<Lease> held;

    InMemoryDistributedLock(InMemoryLockExecutor executor, List<String> keys,
                            long waitNanos, long leaseNanos, String description) {
        this(executor, () -> executor.acquire(keys, waitNanos, leaseNanos, description), description);
    }

    InMemoryDistributedLock(InMemoryLockExecutor executor, Supplier<List<Lease>> acquireAction, String description) {
        super(description);
        this.executor = executor;
        this.acquireAction = acquireAction;
    }

    @Override
    public synchronized void lock() {
        held = acquireAction.get();
    }

    @Override
    public synchronized void unlock() {
        List<Lease> current = held;
        if (current == null || executor.release(current) != current.size()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + description());
        }
        held = null;
    }

    @Override
    public boolean isHeldByCurrentThread() {
        List<Lease> current = held;
        return current != null && executor.isHeld(current);
    }
}
