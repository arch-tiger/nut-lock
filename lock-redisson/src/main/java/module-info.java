/**
 * Redisson 后端模块：基于 RLock / RedissonMultiLock 的锁获取实现。
 */
module io.github.archtiger.nut.lock.redisson {

    requires transitive io.github.archtiger.nut.lock.core;
    requires redisson;
    requires org.jspecify;

    exports io.github.archtiger.nut.lock.redisson;
}
