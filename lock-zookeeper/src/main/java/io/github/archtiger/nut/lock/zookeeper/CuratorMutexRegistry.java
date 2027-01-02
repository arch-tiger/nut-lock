package io.github.archtiger.nut.lock.zookeeper;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Curator 进程内锁实例注册表：按路径复用 InterProcessMutex，使同线程重入计数连续；
 * 每次新建实例会令同线程排到自己临时节点之后直至超时。缓存为有界访问序 LRU，
 * 超容时无条件淘汰最旧条目。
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
            return size() > capacity;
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
