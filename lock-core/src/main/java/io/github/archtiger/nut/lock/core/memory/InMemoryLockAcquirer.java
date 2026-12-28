package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 进程内默认锁获取 SPI：按压缩 key 维护 ReentrantLock 租期，到期换新锁实现自动失效与不误删。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class InMemoryLockAcquirer implements LockAcquirer {

    private static final long POLL_NANOS = LockConstant.TIME_UNIT.toNanos(10);

    private final ConcurrentHashMap<String, Lease> leases = new ConcurrentHashMap<>();

    @Override
    public DistributedLock acquire(LockRequest request) {
        List<String> keys = request.identities().stream().map(this::toCompressedKey).toList();
        LockProperties properties = request.properties();
        long timeout = properties.timeout().toMillis();
        if (timeout <= 0) {
            timeout = LockConstant.DEFAULT_TIMEOUT;
        }
        Long expire = properties.expire() == null ? null : properties.expire().toMillis();
        if (expire != null && expire <= 0) {
            expire = LockConstant.DEFAULT_EXPIRE;
        }
        long waitNanos = LockConstant.TIME_UNIT.toNanos(timeout);
        long leaseNanos = expire == null ? Long.MAX_VALUE : LockConstant.TIME_UNIT.toNanos(expire);
        String identity = describe(request);
        List<Lease> held = acquireBlocking(keys, waitNanos, leaseNanos);
        if (held == null) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
        return new InMemoryDistributedLock(this, held, keys, leaseNanos, identity);
    }

    @Override
    public String toPlainText(LockIdentity identity) {
        return identity.namespace() + ":" + String.join(":", identity.parts());
    }

    @Override
    public String toCompressedKey(LockIdentity identity) {
        return identity.namespace() + ":" + StringUtil.compress(String.join(":", identity.parts()));
    }

    /**
     * 按声明顺序获取全部租期，任一把超时则逆序回滚已获取的锁。
     *
     * @param keys       压缩 key 列表
     * @param waitNanos  获取等待时长（纳秒）
     * @param leaseNanos 固定租期（纳秒），Long.MAX_VALUE 表示不过期
     * @return 已获取的租期列表；超时返回 null
     * @throws InterruptedException 等待期间被中断
     */
    List<Lease> tryAcquireLeases(List<String> keys, long waitNanos, long leaseNanos) throws InterruptedException {
        List<Lease> acquired = new ArrayList<>(keys.size());
        try {
            for (String key : keys) {
                Lease lease = acquireLease(key, waitNanos, leaseNanos);
                if (lease == null) {
                    release(acquired);
                    return null;
                }
                acquired.add(lease);
            }
            return acquired;
        } catch (InterruptedException e) {
            release(acquired);
            throw e;
        }
    }

    /**
     * 阻塞获取全部租期，被中断时恢复中断标志并抛出异常。
     *
     * @param keys       压缩 key 列表
     * @param waitNanos  获取等待时长（纳秒）
     * @param leaseNanos 固定租期（纳秒）
     * @return 已获取的租期列表；超时返回 null
     */
    List<Lease> acquireBlocking(List<String> keys, long waitNanos, long leaseNanos) {
        try {
            return tryAcquireLeases(keys, waitNanos, leaseNanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        }
    }

    /**
     * 逆序释放当前线程持有的锁，返回实际释放的锁数量。
     *
     * @param held 已获取的租期列表
     * @return 释放成功的锁数量
     */
    int release(List<Lease> held) {
        int released = 0;
        for (int i = held.size() - 1; i >= 0; i--) {
            ReentrantLock lock = held.get(i).lock();
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
                released++;
            }
        }
        return released;
    }

    /**
     * 判断当前线程是否仍持有全部当前租期且未到期。
     *
     * @param held 已获取的租期列表
     * @return 全部持有且未过期返回 true
     */
    boolean isHeld(List<Lease> held) {
        long now = System.nanoTime();
        for (Lease lease : held) {
            if (leases.get(lease.key()) != lease
                    || now >= lease.expiresAtNanos()
                    || !lease.lock().isHeldByCurrentThread()) {
                return false;
            }
        }
        return true;
    }

    private Lease acquireLease(String key, long waitNanos, long leaseNanos) throws InterruptedException {
        long start = System.nanoTime();
        while (true) {
            long now = System.nanoTime();
            Lease lease = leases.compute(key, (k, current) ->
                    current == null || now >= current.expiresAtNanos()
                            ? new Lease(k, new ReentrantLock(), deadline(now, leaseNanos))
                            : current);
            long remaining = waitNanos - (now - start);
            if (!lease.lock().tryLock(Math.min(Math.max(0, remaining), POLL_NANOS), TimeUnit.NANOSECONDS)) {
                if (remaining <= 0) {
                    return null;
                }
                continue;
            }
            // 防止租期在等待期间被替换为新锁后仍拿到旧锁
            if (leases.get(key) == lease && System.nanoTime() < lease.expiresAtNanos()) {
                return lease;
            }
            lease.lock().unlock();
            if (remaining <= 0) {
                return null;
            }
        }
    }

    private static long deadline(long now, long leaseNanos) {
        return leaseNanos == Long.MAX_VALUE || leaseNanos > Long.MAX_VALUE - now
                ? Long.MAX_VALUE : now + leaseNanos;
    }

    /**
     * 单个压缩 key 对应的锁租期，到期后由新 ReentrantLock 替换。
     *
     * @param key            压缩 key
     * @param lock           当前租期的可重入锁
     * @param expiresAtNanos 固定到期时间（System.nanoTime 基准），Long.MAX_VALUE 表示不过期
     */
    record Lease(String key, ReentrantLock lock, long expiresAtNanos) {
    }
}
