package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.List;

/**
 * Curator 分布式锁：lock 时获取单锁或联锁，unlock 时校验全部持有后逆序释放、忽略单把失败。
 * <p>
 * mutex 实例由 {@link CuratorLockExecutor} 按路径复用，此处不再新建，保证同线程重入计数连续。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class CuratorDistributedLock extends AbstractDistributedLock {

    private final List<InterProcessMutex> mutexes;
    private final List<InterProcessLock> locks;
    private final long waitMillis;
    private volatile InterProcessLock delegate;

    CuratorDistributedLock(List<InterProcessMutex> mutexes, long waitMillis, String description) {
        super(description);
        this.mutexes = List.copyOf(mutexes);
        this.locks = List.copyOf(mutexes);
        this.waitMillis = waitMillis;
    }

    @Override
    public synchronized void lock() {
        InterProcessLock lock = locks.size() == 1
                ? locks.get(0)
                : new InterProcessMultiLock(locks);
        boolean acquired;
        try {
            acquired = lock.acquire(waitMillis, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + description(), e);
        }
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + description());
        }
        this.delegate = lock;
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
        }
    }

    @Override
    public boolean isHeldByCurrentThread() {
        List<InterProcessMutex> current = mutexes;
        return current != null && !current.isEmpty()
                && current.stream().allMatch(InterProcessMutex::isOwnedByCurrentThread);
    }
}
