package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Curator 的执行层：按锁计算产物组装延迟加锁的分布式锁，lock 时才从注册表取锁并获取。
 * <p>
 * ZooKeeper 临时顺序节点随客户端会话失效自动释放，故 expire 不参与加锁；
 * timeout 作为 acquire 的等待时间，超时未获取抛异常。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorLockExecutor implements LockExecutor {

    private final InterProcessLockRegistry registry;

    public CuratorLockExecutor(CuratorFramework client) {
        this(new CuratorMutexRegistry(client));
    }

    public CuratorLockExecutor(InterProcessLockRegistry registry) {
        this.registry = registry;
    }

    @Override
    public DistributedLock execute(LockBundle bundle) {
        if (bundle == null) {
            throw new IllegalArgumentException("LockExecutor requires a lock bundle");
        }
        List<InterProcessLock> locks = new ArrayList<>(bundle.items().size());
        for (LockItem item : bundle.items()) {
            locks.add(registry.obtain(item.key()));
        }
        return new CuratorDistributedLock(locks, bundle.properties().timeout(), bundle.planText());
    }
}
