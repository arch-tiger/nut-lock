package io.github.archtiger.nut.lock.core.spec;

import org.jspecify.annotations.NonNull;

import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

/**
 * 一把已在分布式后端获取成功的锁实例，在 JDK {@link Lock} 语义上扩展持有状态查询与锁标识，
 * 并实现 {@link AutoCloseable} 支持 try-with-resources 自动释放。
 * <p>
 * 行为对齐 Redisson RLock：JDK Lock 的阻塞与超时获取、释放均真实实现，
 * 仅 {@link #newCondition()} 不支持，默认抛 {@link UnsupportedOperationException}。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface DistributedLock extends Lock, AutoCloseable {

    @Override
    default @NonNull Condition newCondition() {
        throw new UnsupportedOperationException("DistributedLock does not support newCondition");
    }

    /**
     * 获取该锁在分布式后端的身份标识，即 LockIdentity 拼接后的完整 Redis key。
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

    /**
     * 释放当前持有的锁，供 try-with-resources 自动调用；
     * 先判持有状态再释放，避免锁已超时自动释放后重复 unlock 触发后端异常。
     */
    @Override
    default void close() {
        if (isHeldByCurrentThread()) {
            unlock();
        }
    }
}
