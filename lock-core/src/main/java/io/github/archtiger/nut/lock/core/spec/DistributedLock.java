package io.github.archtiger.nut.lock.core.spec;

/**
 * 一把已在分布式后端获取成功的锁实例，仅支持释放与状态查询，不继承 JDK {@code Lock}。
 * <p>
 * 句柄代表已获取的锁，再次获取会绕过 acquire 阶段的 timeout/expire，Condition 无法跨进程生效，
 * 因此不提供获取方法与条件队列。释放统一走 {@link #unlock()}，不引入 AutoCloseable——
 * close() 的「只调一次」心智模型与锁句柄语义冲突。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface DistributedLock {

    /**
     * 释放当前线程持有的锁。
     *
     * @throws IllegalMonitorStateException 当前线程未持有该锁
     */
    void unlock();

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
