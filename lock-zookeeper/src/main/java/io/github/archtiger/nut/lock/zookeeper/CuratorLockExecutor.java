package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于 Curator 的执行层：按锁计算产物组装延迟加锁的分布式锁，lock 时才获取 InterProcessLock。
 * <p>
 * ZooKeeper 临时顺序节点随客户端会话失效自动释放，故 expire 不参与加锁；
 * timeout 作为 acquire 的等待时间，超时未获取抛异常。
 * <p>
 * 按锁路径复用 {@link InterProcessMutex} 实例：Curator 重入计数保存在实例 threadData 中，
 * 每次新建实例会令同线程再次获取同一路径时排到自己节点之后直至超时；复用实例后重入语义
 * 与 Redisson、内存锁对齐。缓存为有界访问序 LRU，仅淘汰本进程未持有的条目，被持有的绝不回收。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorLockExecutor implements LockExecutor {

    private static final int CACHE_CAPACITY = 30_000;

    private final CuratorFramework client;
    private final ReentrantLock registryLock = new ReentrantLock();
    private final Map<String, InterProcessMutex> mutexRegistry =
            new LinkedHashMap<>(16, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, InterProcessMutex> eldest) {
                    return size() > CACHE_CAPACITY && !eldest.getValue().isAcquiredInThisProcess();
                }
            };

    public CuratorLockExecutor(CuratorFramework client) {
        this.client = client;
    }

    @Override
    public DistributedLock execute(LockBundle bundle) {
        if (bundle == null) {
            throw new IllegalArgumentException("LockExecutor requires a lock bundle");
        }
        List<InterProcessMutex> mutexes = new ArrayList<>();
        for (LockItem item : bundle.items()) {
            mutexes.add(mutexFor(item.key()));
        }
        return new CuratorDistributedLock(mutexes, bundle.properties().timeout(), bundle.planText());
    }

    /**
     * 按路径取已缓存的 mutex，缺失时新建；缓存操作加锁以保证 LRU 淘汰与建实例原子。
     *
     * @param path 锁路径
     * @return 该路径复用的 mutex 实例
     */
    private InterProcessMutex mutexFor(String path) {
        registryLock.lock();
        try {
            InterProcessMutex mutex = mutexRegistry.get(path);
            if (mutex == null) {
                mutex = new InterProcessMutex(client, path);
                mutexRegistry.put(path, mutex);
            }
            return mutex;
        } finally {
            registryLock.unlock();
        }
    }
}
