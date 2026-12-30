package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Curator 的执行层：单锁用 InterProcessMutex，联锁用 InterProcessMultiLock。
 * <p>
 * ZooKeeper 临时顺序节点随客户端会话失效自动释放，故 expire 不参与加锁；
 * timeout 作为 acquire 的等待时间，超时未获取抛异常。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorLockExecutor implements LockExecutor {

    private final CuratorFramework client;

    public CuratorLockExecutor(CuratorFramework client) {
        this.client = client;
    }

    @Override
    public LockHandle execute(List<LockInfo> infos) {
        if (infos == null || infos.isEmpty()) {
            throw new IllegalArgumentException("LockExecutor requires at least one lock info");
        }
        List<InterProcessMutex> mutexes = new ArrayList<>();
        List<InterProcessLock> locks = new ArrayList<>();
        for (LockInfo info : infos) {
            InterProcessMutex mutex = new InterProcessMutex(client, info.key());
            mutexes.add(mutex);
            locks.add(mutex);
        }
        InterProcessLock lock = locks.size() == 1 ? locks.get(0) : new InterProcessMultiLock(locks);
        String identity = describe(infos);

        boolean acquired;
        try {
            acquired = lock.acquire(LockTimeUtil.timeout(infos.get(0).properties()), LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
        return new CuratorLockHandle(lock, List.copyOf(mutexes), identity);
    }
}
