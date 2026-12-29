package io.github.archtiger.nut.lock.core.spec;

import org.jspecify.annotations.NonNull;

import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

/**
 * 一把已在分布式后端获取成功的锁实例，在 JDK {@link Lock} 语义上扩展持有状态查询与锁标识。
 * <p>
 * 行为对齐 Redisson RLock：JDK Lock 的阻塞与超时获取、释放均真实实现，
 * 仅 {@link #newCondition()} 不支持，默认抛 {@link UnsupportedOperationException}。
 * 释放统一走 {@link #unlock()}，不引入 AutoCloseable——Lock 可重入，close() 的「只调一次」心智模型与之冲突。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface DistributedLock extends Lock {

    @Override
    default @NonNull Condition newCondition() {
        throw new UnsupportedOperationException("DistributedLock does not support newCondition");
    }

    /**
     * 获取该锁在分布式后端的身份标识字符串，由后端实现组装（可能已压缩），供日志与排障使用。
     *
     * @return 锁身份标识
     */
    String identity();

    /**
     * 当前线程是否仍持有该锁。
     *
     * @return 持有返回 true
     */
    boolean isHeldByCurrentThread();
}
