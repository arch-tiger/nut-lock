package io.github.archtiger.nut.lock.core.spec;

import io.github.archtiger.nut.lock.core.model.LockRequest;

/**
 * 后端获取锁 SPI：接收 lock-core 解析出的加锁请求，执行实际获取并返回已持有的锁句柄。
 * <p>
 * LockRequest 携带的 LockProperties 已是解析后的最终值（timeout/expire 完成全局默认填充），
 * 实现方只负责单锁与联锁分发、加锁失败异常抛出；「获取→执行→释放」的编排由 NutLockTemplate 承担。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface LockAcquirer {

    /**
     * 获取一次锁，成功则返回已持有的锁实例。
     *
     * @param request 一次加锁请求（单锁 identities.size()==1，联锁 &gt;1）
     * @return 已成功获取的锁实例，调用方负责 finally 中 {@link DistributedLock#unlock()}
     */
    DistributedLock acquire(LockRequest request);
}
