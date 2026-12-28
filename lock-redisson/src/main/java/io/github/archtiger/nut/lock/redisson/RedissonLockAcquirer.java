package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 基于 Redisson 的 LockAcquirer 实现：单锁用 getLock，联锁用 getMultiLock。
 * <p>
 * expire 为 null 时不传 leaseTime，交 Redisson watchdog 自动续期；
 * timeout 作为 tryLock 的等待时间，超时未获取抛异常。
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
        RLock lock = request.isMultiLock() ? multiLock(request) : singleLock(request);
        LockProperties properties = request.properties();
        long waitMillis = properties.timeout().toMillis();
        Long leaseMillis = properties.expire() == null ? null : properties.expire().toMillis();
        boolean acquired = tryAcquire(lock, waitMillis, leaseMillis);
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + describe(request));
        }
        return new RedissonDistributedLock(lock, describe(request));
    }

    /**
     * 取单把 RLock：identities 仅一项时使用。
     */
    private RLock singleLock(LockRequest request) {
        LockIdentity identity = request.identities().get(0);
        return redisson.getLock(toRedisKey(identity));
    }

    /**
     * 组装联锁 RMultiLock：identities 按声明顺序转为 RLock 数组，获取与释放均按此顺序。
     */
    private RLock multiLock(LockRequest request) {
        RLock[] locks = request.identities().stream()
                .map(id -> redisson.getLock(toRedisKey(id)))
                .toArray(RLock[]::new);
        return redisson.getMultiLock(locks);
    }

    /**
     * 带超时尝试获取；leaseMillis 为 null 时走 watchdog 自动续期，否则按指定过期时间释放。
     * 等待期间被中断时恢复中断标志并抛出异常。
     */
    private boolean tryAcquire(RLock lock, long waitMillis, Long leaseMillis) {
        try {
            if (leaseMillis == null) {
                return lock.tryLock(waitMillis, TimeUnit.MILLISECONDS);
            }
            return lock.tryLock(waitMillis, leaseMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        }
    }

    /**
     * LockIdentity 转 Redis key：namespace 保持明文便于按业务域排查，parts 拼接后经 XXH3-128 压缩为定长 key。
     * 压缩为 Redis 场景特有需求——ZK 等后端可按需跳过压缩。
     */
    private String toRedisKey(LockIdentity identity) {
        String compressed = StringUtil.compress(String.join(":", identity.parts()));
        return identity.namespace() + ":" + compressed;
    }

    /**
     * 拼接所有锁 key 为逗号分隔串，用于异常信息与锁句柄的 identity() 返回值。
     */
    private String describe(LockRequest request) {
        return request.identities().stream()
                .map(this::toRedisKey)
                .collect(Collectors.joining(","));
    }
}
