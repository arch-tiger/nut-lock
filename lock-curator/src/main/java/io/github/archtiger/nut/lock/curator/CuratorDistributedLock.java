package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Curator InterProcessLock 的 DistributedLock 句柄实现；单锁与联锁统一委托 InterProcessLock
 * （InterProcessMultiLock 同样实现该接口）。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class CuratorDistributedLock implements DistributedLock {

    private final InterProcessLock delegate;
    private final List<InterProcessMutex> mutexes;
    private final String identity;

    public CuratorDistributedLock(InterProcessLock delegate, List<InterProcessMutex> mutexes, String identity) {
        this.delegate = delegate;
        this.mutexes = mutexes;
        this.identity = identity;
    }

    @Override
    public void lock() {
        try {
            delegate.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
    }

    @Override
    public void lockInterruptibly() throws InterruptedException {
        try {
            delegate.acquire();
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
    }

    @Override
    public boolean tryLock() {
        try {
            return delegate.acquire(0, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
    }

    @Override
    public boolean tryLock(long time, @NonNull TimeUnit unit) throws InterruptedException {
        try {
            return delegate.acquire(time, unit);
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
    }

    @Override
    public void unlock() {
        if (!isHeldByCurrentThread()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + identity);
        }
        try {
            delegate.release();
        } catch (Exception e) {
            throw new IllegalStateException("Lock release failed: " + identity, e);
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return mutexes.stream().allMatch(InterProcessMutex::isOwnedByCurrentThread);
    }

    @Override
    public String identity() {
        return identity;
    }
}
