package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.spec.AbstractDistributedLock;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.ArrayList;
import java.util.List;

/**
 * Curator 分布式锁：lock 时获取单锁或联锁，unlock 时校验全部持有后逆序释放、忽略单把失败。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class CuratorDistributedLock extends AbstractDistributedLock {

    private final CuratorFramework client;
    private final List<String> keys;
    private final long waitMillis;
    private volatile InterProcessLock delegate;
    private volatile List<InterProcessMutex> mutexes;

    CuratorDistributedLock(CuratorFramework client, List<String> keys, long waitMillis, String description) {
        super(description);
        this.client = client;
        this.keys = keys;
        this.waitMillis = waitMillis;
    }

    @Override
    public synchronized void lock() {
        List<InterProcessMutex> created = new ArrayList<>();
        List<InterProcessLock> locks = new ArrayList<>();
        for (String key : keys) {
            InterProcessMutex mutex = new InterProcessMutex(client, key);
            created.add(mutex);
            locks.add(mutex);
        }
        InterProcessLock lock = locks.size() == 1 ? locks.get(0) : new InterProcessMultiLock(locks);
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
        this.mutexes = List.copyOf(created);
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
