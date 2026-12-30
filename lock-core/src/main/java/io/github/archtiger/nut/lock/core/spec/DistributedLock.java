package io.github.archtiger.nut.lock.core.spec;

/**
 * 框架自有的分布式锁：延迟执行语义，构造与描述阶段不触达后端，调用 {@link #lock()} 时才真正加锁；
 * 不继承 JDK {@code Lock} 与 {@code AutoCloseable}，也不暴露后端原生锁实现。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface DistributedLock {

    /**
     * 触发延迟加锁，按获取阶段产出的属性向后端真正获取锁；调用前不持有锁。
     *
     * @throws IllegalStateException 获取锁超时或被中断
     */
    void lock();

    /**
     * 释放当前线程持有的锁。
     *
     * @throws IllegalMonitorStateException 当前线程未持有该锁
     */
    void unlock();

    /**
     * 当前线程是否仍持有该锁（联锁为全部持有）。
     *
     * @return 持有返回 true
     */
    boolean isHeldByCurrentThread();

    /**
     * 返回获取阶段生成的锁描述，供异常信息与日志使用。
     *
     * @return 锁描述
     */
    String description();
}
