package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.apache.curator.framework.CuratorFramework;

import java.util.List;

/**
 * 基于 Curator 的执行层：按锁计算产物组装延迟加锁的分布式锁，lock 时才获取 InterProcessLock。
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
    public DistributedLock execute(LockBundle bundle) {
        if (bundle == null) {
            throw new IllegalArgumentException("LockExecutor requires a lock bundle");
        }
        List<String> keys = bundle.items().stream().map(LockItem::key).toList();
        return new CuratorDistributedLock(client, keys,
                bundle.properties().timeout(), bundle.planText());
    }
}
