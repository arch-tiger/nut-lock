package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.List;

/**
 * Redisson 分布式锁：lock 时按 key 组装单锁或联锁并获取，unlock 时委托 RLock 释放。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class RedissonDistributedLock extends AbstractDistributedLock {

    private final RedissonClient client;
    private final List<String> keys;
    private final long waitMillis;
    private final long leaseMillis;
    private volatile RLock delegate;

    RedissonDistributedLock(RedissonClient client, List<String> keys,
                            long waitMillis, long leaseMillis, String description) {
        super(description);
        this.client = client;
        this.keys = keys;
        this.waitMillis = waitMillis;
        this.leaseMillis = leaseMillis;
    }

    @Override
    public synchronized void lock() {
        RLock[] delegates = keys.stream().map(client::getLock).toArray(RLock[]::new);
        RLock lock = delegates.length > 1 ? client.getMultiLock(delegates) : delegates[0];
        if (!tryAcquire(lock, waitMillis, leaseMillis)) {
            throw new IllegalStateException("Lock acquire timed out: " + description());
        }
        this.delegate = lock;
    }

    @Override
    public void unlock() {
        RLock current = delegate;
        if (current == null) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + description());
        }
        current.unlock();
    }

    @Override
    public boolean isHeldByCurrentThread() {
        RLock current = delegate;
        return current != null && current.isHeldByCurrentThread();
    }

    /**
     * 带超时与过期时间尝试获取；等待期间被中断时恢复中断标志并抛出异常。
     */
    private boolean tryAcquire(RLock lock, long waitMillis, long leaseMillis) {
        try {
            return lock.tryLock(waitMillis, leaseMillis, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        }
    }
}
