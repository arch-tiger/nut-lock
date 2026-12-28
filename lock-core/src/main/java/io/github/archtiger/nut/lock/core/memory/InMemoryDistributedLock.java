package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer.Lease;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 进程内锁句柄，委托 InMemoryLockAcquirer 实现 JDK Lock 语义。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class InMemoryDistributedLock implements DistributedLock {

    private final InMemoryLockAcquirer acquirer;
    private final List<String> keys;
    private final long leaseNanos;
    private final String identity;
    private volatile List<Lease> held;

    public InMemoryDistributedLock(InMemoryLockAcquirer acquirer, List<Lease> held, List<String> keys,
                                   long leaseNanos, String identity) {
        this.acquirer = acquirer;
        this.held = List.copyOf(held);
        this.keys = List.copyOf(keys);
        this.leaseNanos = leaseNanos;
        this.identity = identity;
    }

    @Override
    public void lock() {
        if (acquireBlocking(Long.MAX_VALUE) == null) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
    }

    @Override
    public void lockInterruptibly() throws InterruptedException {
        List<Lease> acquired = acquirer.tryAcquireLeases(keys, Long.MAX_VALUE, leaseNanos);
        if (acquired == null) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
        held = acquired;
    }

    @Override
    public boolean tryLock() {
        return acquireBlocking(0) != null;
    }

    @Override
    public boolean tryLock(long time, @NonNull TimeUnit unit) throws InterruptedException {
        List<Lease> acquired = acquirer.tryAcquireLeases(keys, unit.toNanos(time), leaseNanos);
        if (acquired == null) {
            return false;
        }
        held = acquired;
        return true;
    }

    @Override
    public void unlock() {
        if (acquirer.release(held) == 0) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + identity);
        }
    }

    @Override
    public void close() {
        acquirer.release(held);
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return acquirer.isHeld(held);
    }

    @Override
    public String identity() {
        return identity;
    }

    private List<Lease> acquireBlocking(long waitNanos) {
        List<Lease> acquired = acquirer.acquireBlocking(keys, waitNanos, leaseNanos);
        if (acquired != null) {
            held = acquired;
        }
        return acquired;
    }
}
