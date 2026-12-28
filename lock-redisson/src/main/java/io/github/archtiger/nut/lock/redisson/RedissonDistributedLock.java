package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.jspecify.annotations.NonNull;
import org.redisson.api.RLock;

import java.util.concurrent.TimeUnit;

/**
 * 基于 Redisson RLock 的 DistributedLock 句柄实现；单锁与联锁统一委托 RLock
 * （RedissonMultiLock 同样实现 RLock）。
 * <p>
 * 覆写 close()：RedissonMultiLock.unlock() 内部逐个释放子锁但不判持有，
 * 某子锁过期后 unlock 会抛 IllegalMonitorStateException，此处捕获并忽略，
 * 避免联锁中一把锁过期导致其余锁释放被中断。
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

    /**
     * 覆写默认 close：直接委托 unlock()，捕获「未持有」异常静默忽略。
     * 联锁场景下某子锁已过期时，RedissonMultiLock.unlock() 抛 IllegalMonitorStateException，
     * 捕获后不影响其余子锁的释放。
     */
    @Override
    public void close() {
        try {
            delegate.unlock();
        } catch (IllegalMonitorStateException e) {
            // 锁已过期或非当前线程持有，无需释放
        }
    }
}
