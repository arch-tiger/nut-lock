package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.jspecify.annotations.NonNull;
import org.redisson.api.RLock;

import java.util.concurrent.TimeUnit;

/**
 * 基于 Redisson RLock 的 DistributedLock 句柄实现；单锁与联锁统一委托 RLock
 * （RedissonMultiLock 同样实现 RLock）。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class RedissonDistributedLock implements DistributedLock {

    private final RLock delegate;
    private final String identity;

    public RedissonDistributedLock(RLock delegate, String identity) {
        this.delegate = delegate;
        this.identity = identity;
    }

    @Override
    public void lock() {
        delegate.lock();
    }

    @Override
    public void lockInterruptibly() throws InterruptedException {
        delegate.lockInterruptibly();
    }

    @Override
    public boolean tryLock() {
        return delegate.tryLock();
    }

    @Override
    public boolean tryLock(long time, @NonNull TimeUnit unit) throws InterruptedException {
        return delegate.tryLock(time, unit);
    }

    @Override
    public void unlock() {
        delegate.unlock();
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return delegate.isHeldByCurrentThread();
    }

    @Override
    public String identity() {
        return identity;
    }
}
