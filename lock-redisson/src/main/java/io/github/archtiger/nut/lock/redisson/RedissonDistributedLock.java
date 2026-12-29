package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.redisson.api.RLock;

/**
 * 基于 Redisson RLock 的 DistributedLock 句柄实现；单锁与联锁统一委托 RLock
 * （RedissonMultiLock 同样实现 RLock）。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class RedissonDistributedLock extends AbstractDistributedLock {

    private final RLock delegate;

    public RedissonDistributedLock(RLock delegate, String identity) {
        super(identity);
        this.delegate = delegate;
    }

    @Override
    public void unlock() {
        delegate.unlock();
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return delegate.isHeldByCurrentThread();
    }
}
