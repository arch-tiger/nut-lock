package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

/**
 * 基于 Redisson 的 LockAcquirer 实现：单锁用 getLock/getFencedLock，联锁用 getMultiLock。
 * <p>
 * expire 为非正数时按默认过期时间释放；
 * timeout 作为 tryLock 的等待时间，超时未获取抛异常。
 * fencing 启用时委托 Redisson 原生 RFencedLock，token 由后端生成但不向上暴露。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class RedissonLockAcquirer implements LockAcquirer {

    private final RedissonClient redisson;

    public RedissonLockAcquirer(RedissonClient redisson) {
        this.redisson = redisson;
    }

    @Override
    public DistributedLock acquire(LockRequest request) {
        LockProperties properties = request.properties();
        boolean fencing = properties.fencingEnabled();
        RLock[] delegates = request.identities().stream()
                .map(id -> lockForKey(id, fencing))
                .toArray(RLock[]::new);
        RLock lock = request.isMultiLock() ? redisson.getMultiLock(delegates) : delegates[0];
        boolean acquired = tryAcquire(lock, LockTimeUtil.timeout(properties), LockTimeUtil.expire(properties));
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + describe(request));
        }
        return new RedissonDistributedLock(lock, describe(request));
    }

    /**
     * 按 fencing 开关取对应 RLock：启用时返回 RFencedLock，普通 tryLock 路径同样会触发 token 自增。
     */
    private RLock lockForKey(LockIdentity id, boolean fencing) {
        String key = toCompressedKey(id);
        return fencing ? redisson.getFencedLock(key) : redisson.getLock(key);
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

    /**
     * LockIdentity 转压缩 Redis key：namespace 保持明文便于按业务域排查，parts 拼接后经 XXH3-128 压缩为定长 key。
     * 压缩为 Redis 场景特有需求——ZK 等后端可按需跳过压缩。
     */
    @Override
    public String toCompressedKey(LockIdentity identity) {
        String compressed = identity.compressedParts();
        return identity.namespace() + ":" + compressed;
    }
}
