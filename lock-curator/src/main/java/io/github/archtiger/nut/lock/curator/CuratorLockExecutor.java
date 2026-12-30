package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.apache.curator.framework.CuratorFramework;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 基于 Curator 的执行层：按单锁信息组装延迟加锁的分布式锁，lock 时才获取 InterProcessLock。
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
    public DistributedLock execute(List<LockInfo> infos) {
        if (infos == null || infos.isEmpty()) {
            throw new IllegalArgumentException("LockExecutor requires at least one lock info");
        }
        List<String> keys = infos.stream().map(LockInfo::key).toList();
        String description = infos.stream().map(LockInfo::description).collect(Collectors.joining(","));
        return new CuratorDistributedLock(client, keys,
                infos.get(0).properties().timeout(), description);
    }
}
