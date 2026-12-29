package io.github.archtiger.nut.lock.core.spec;

import org.jspecify.annotations.NonNull;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

/**
 * 一把已在分布式后端获取成功的锁实例，仅支持释放与状态查询，扩展 JDK {@link Lock} 的持有状态查询与锁标识。
 * <p>
 * JDK Lock 的四个获取方法与 {@link #newCondition()} 均默认抛 {@link UnsupportedOperationException}：
 * 句柄代表已获取的锁，再次获取会绕过 acquire 阶段的 timeout/expire，Condition 无法跨进程生效。
 * 释放统一走 {@link #unlock()}，不引入 AutoCloseable——close() 的「只调一次」心智模型与锁句柄语义冲突。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface DistributedLock extends Lock {

    @Override
    default void lock() {
        throw new UnsupportedOperationException("DistributedLock does not support lock acquisition");
    }

    @Override
    default void lockInterruptibly() throws InterruptedException {
        throw new UnsupportedOperationException("DistributedLock does not support lock acquisition");
    }

    @Override
    default boolean tryLock() {
        throw new UnsupportedOperationException("DistributedLock does not support lock acquisition");
    }

    @Override
    default boolean tryLock(long time, @NonNull TimeUnit unit) throws InterruptedException {
        throw new UnsupportedOperationException("DistributedLock does not support lock acquisition");
    }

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
