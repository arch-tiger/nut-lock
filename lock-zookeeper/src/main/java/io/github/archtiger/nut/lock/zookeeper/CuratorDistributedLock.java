package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;

import java.util.List;

/**
 * Curator 分布式锁：lock 时获取单锁或联锁，unlock 时校验当前线程持有后逆序释放。
 * <p>
 * 锁实例由注入的注册表按路径复用；持有线程与重入计数由本对象维护，不依赖底层实现的线程级判定；
 * 释放失败时保留持有状态。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class CuratorDistributedLock extends AbstractDistributedLock {

    private final List<InterProcessLock> locks;
    private final long waitMillis;
    private final Object stateLock = new Object();
    private Thread owner;
    private int holdCount;
    private InterProcessLock delegate;

    CuratorDistributedLock(List<InterProcessLock> locks, long waitMillis, String description) {
        super(description);
        this.locks = List.copyOf(locks);
        this.waitMillis = waitMillis;
    }

    @Override
    public void lock() {
        synchronized (stateLock) {
            if (owner == Thread.currentThread()) {
                holdCount++;
                return;
            }
        }
        InterProcessLock lock = locks.size() == 1
                ? locks.get(0)
                : new InterProcessMultiLock(locks);
        boolean locked;
        try {
            locked = lock.acquire(waitMillis, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + description(), e);
        }
        if (!locked) {
            throw new IllegalStateException("Lock acquire timed out: " + description());
        }
        synchronized (stateLock) {
            owner = Thread.currentThread();
            holdCount = 1;
            delegate = lock;
        }
    }

    @Override
    public void unlock() {
        synchronized (stateLock) {
            if (owner != Thread.currentThread()) {
                throw new IllegalMonitorStateException("Lock is not held by current thread: " + description());
            }
            if (holdCount > 1) {
                holdCount--;
                return;
            }
            try {
                delegate.release();
            } catch (Exception e) {
                throw new IllegalStateException("Lock release failed: " + description(), e);
            }
            owner = null;
            holdCount = 0;
            delegate = null;
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        synchronized (stateLock) {
            return owner == Thread.currentThread();
        }
    }
}
