package io.github.archtiger.nut.lock.core.spec.execute;

import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;

import java.util.List;

/**
 * 执行层 SPI：消费获取层产出的 {@link LockInfo}，组装延迟加锁的 {@link DistributedLock}。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface LockExecutor {

    /**
     * 按信息列表组装分布式锁，此时不触达后端；调用 {@link DistributedLock#lock()} 时才真正加锁。
     *
     * @param infos 单锁信息列表（一项为单锁，多项为联锁，按声明顺序）
     * @return 延迟加锁的分布式锁
     */
    DistributedLock execute(List<LockInfo> infos);
}
