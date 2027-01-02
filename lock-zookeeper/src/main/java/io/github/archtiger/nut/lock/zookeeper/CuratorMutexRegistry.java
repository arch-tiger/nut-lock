package io.github.archtiger.nut.lock.zookeeper;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * 进程内 InterProcessMutex 实例注册表：按路径复用实例，命中时同线程重入计数连续；
 * 同路径旧实例仍被本进程持有时新建实例，同线程会排到自己临时节点之后直至超时。
 * 按访问序 LRU 淘汰：超容且最旧条目未被本进程持有时仅淘汰该条目；最旧条目被持有则本次不淘汰，容量可被突破。
 *
 * @author LiXin
 * @since 2027/1/1
 */
public class CuratorMutexRegistry implements InterProcessLockRegistry {

    private static final int CACHE_CAPACITY = 30_000;

    private final int capacity;
    private final Function<String, InterProcessMutex> mutexFactory;
    private final ReentrantLock registryLock = new ReentrantLock();
    private final Map<String, InterProcessMutex> mutexRegistry = new LinkedHashMap<>(16, 0.75F, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, InterProcessMutex> eldest) {
            return size() > capacity && !eldest.getValue().isAcquiredInThisProcess();
        }
    };

    public CuratorMutexRegistry(CuratorFramework client) {
        this(CACHE_CAPACITY, path -> new InterProcessMutex(client, path));
    }

    CuratorMutexRegistry(int capacity, Function<String, InterProcessMutex> mutexFactory) {
        this.capacity = capacity;
        this.mutexFactory = mutexFactory;
    }

    @Override
    public InterProcessLock obtain(String path) {
        registryLock.lock();
        try {
            return mutexRegistry.computeIfAbsent(path, mutexFactory);
        } finally {
            registryLock.unlock();
        }
    }
}
