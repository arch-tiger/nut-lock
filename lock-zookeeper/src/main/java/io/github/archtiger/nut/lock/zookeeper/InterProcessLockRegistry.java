package io.github.archtiger.nut.lock.zookeeper;

import org.apache.curator.framework.recipes.locks.InterProcessLock;

/**
 * 按锁路径提供可复用进程间锁实例的注册表入口。
 *
 * @author LiXin
 * @since 2027/1/1
 */
@FunctionalInterface
public interface InterProcessLockRegistry {

    /**
     * 按路径取锁实例，条目仍在缓存时同一路径返回同一实例以保证同线程重入计数连续。
     *
     * @param path 锁路径
     * @return 可复用的进程间锁实例
     */
    InterProcessLock obtain(String path);
}
