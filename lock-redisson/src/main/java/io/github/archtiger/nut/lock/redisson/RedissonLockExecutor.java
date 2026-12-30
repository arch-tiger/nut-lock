package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.List;

/**
 * 基于 Redisson 的执行层：单锁用 getLock，联锁用 getMultiLock，按单锁信息中的时长加锁。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class RedissonLockExecutor implements LockExecutor {

    private final RedissonClient redisson;

    public RedissonLockExecutor(RedissonClient redisson) {
        this.redisson = redisson;
    }

    @Override
    public LockHandle execute(List<LockInfo> infos) {
        if (infos == null || infos.isEmpty()) {
            throw new IllegalArgumentException("LockExecutor requires at least one lock info");
        }
        RLock[] delegates = infos.stream()
                .map(info -> redisson.getLock(info.key()))
                .toArray(RLock[]::new);
        RLock lock = infos.size() > 1 ? redisson.getMultiLock(delegates) : delegates[0];
        String identity = describe(infos);
        boolean acquired = tryAcquire(lock,
                LockTimeUtil.timeout(infos.get(0).properties()), LockTimeUtil.expire(infos.get(0).properties()));
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
        return new RedissonLockHandle(lock, identity);
    }

    /**
     * 带超时与过期时间尝试获取；等待期间被中断时恢复中断标志并抛出异常。
     */
    private boolean tryAcquire(RLock lock, long waitMillis, long leaseMillis) {
        try {
            return lock.tryLock(waitMillis, leaseMillis, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        }
    }
}
