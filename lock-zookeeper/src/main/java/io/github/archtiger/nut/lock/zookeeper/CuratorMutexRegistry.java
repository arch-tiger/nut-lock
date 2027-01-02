package io.github.archtiger.nut.lock.zookeeper;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Curator 进程内锁实例注册表：按路径复用 InterProcessMutex，使同线程重入计数连续；
 * 每次新建实例会令同线程排到自己临时节点之后直至超时。缓存为有界访问序 LRU：
 * 新建实例使条目数超容量时，从最旧条目起淘汰未持有条目直至不超容量；本进程持有的条目
 * 不淘汰，全部持有时容量可暂时超限。
 *
 * @author LiXin
 * @since 2027/1/1
 */
public class CuratorMutexRegistry implements InterProcessLockRegistry {

    private static final int CACHE_CAPACITY = 30_000;

    private final int capacity;
    private final Function<String, InterProcessMutex> mutexFactory;
    private final ReentrantLock registryLock = new ReentrantLock();
    private final Map<String, InterProcessMutex> mutexRegistry = new LinkedHashMap<>(16, 0.75F, true);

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
            InterProcessMutex mutex = mutexRegistry.get(path);
            if (mutex != null) {
                return mutex;
            }
            mutex = mutexFactory.apply(path);
            mutexRegistry.put(path, mutex);
            evictExcess(mutex);
            return mutex;
        } finally {
            registryLock.unlock();
        }
    }

    private void evictExcess(InterProcessMutex created) {
        Iterator<InterProcessMutex> iterator = mutexRegistry.values().iterator();
        while (mutexRegistry.size() > capacity && iterator.hasNext()) {
            InterProcessMutex oldest = iterator.next();
            if (oldest == created) {
                return;
            }
            if (!oldest.isAcquiredInThisProcess()) {
                iterator.remove();
            }
        }
    }
}
