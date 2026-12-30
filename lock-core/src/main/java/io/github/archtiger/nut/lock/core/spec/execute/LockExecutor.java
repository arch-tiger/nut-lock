package io.github.archtiger.nut.lock.core.spec.execute;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;

/**
 * 执行层 SPI：消费获取层产出的 {@link LockBundle}，组装延迟加锁的 {@link DistributedLock}。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface LockExecutor {

    /**
     * 按锁计算产物组装分布式锁，此时不触达后端；调用 {@link DistributedLock#lock()} 时才真正加锁。
     *
     * @param bundle 锁计算产物（至少一项锁项：一项为单锁，多项为联锁，按声明顺序）
     * @return 延迟加锁的分布式锁
     */
    DistributedLock execute(LockBundle bundle);
}
