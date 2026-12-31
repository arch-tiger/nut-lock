/**
 * Curator 后端模块：基于 InterProcessMutex / InterProcessMultiLock 的锁获取实现。
 */
module io.github.archtiger.nut.lock.zookeeper {

    requires transitive io.github.archtiger.nut.lock.core;
    requires curator.framework;
    requires curator.recipes;
    requires org.jspecify;

    exports io.github.archtiger.nut.lock.zookeeper;
}
