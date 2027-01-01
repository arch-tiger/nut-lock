package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;

import java.util.List;

/**
 * Curator 分布式锁：lock 时获取单锁或联锁，unlock 时校验全部持有后逆序释放、忽略单把失败。
 * <p>
 * 锁实例由注入的注册表按路径复用，持有状态由本对象维护，不依赖具体锁实现的线程级判定。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class CuratorDistributedLock extends AbstractDistributedLock {

    private final List<InterProcessLock> locks;
    private final long waitMillis;
    private volatile InterProcessLock delegate;
    private volatile boolean acquired;

    CuratorDistributedLock(List<InterProcessLock> locks, long waitMillis, String description) {
        super(description);
        this.locks = List.copyOf(locks);
        this.waitMillis = waitMillis;
    }

    @Override
    public synchronized void lock() {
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
        this.delegate = lock;
        this.acquired = true;
    }

    @Override
    public void unlock() {
        if (!isHeldByCurrentThread()) {
            throw new IllegalMonitorStateException("Lock is not held by current thread: " + description());
        }
        try {
            delegate.release();
        } catch (Exception e) {
            throw new IllegalStateException("Lock release failed: " + description(), e);
        } finally {
            acquired = false;
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        return acquired;
    }
}
