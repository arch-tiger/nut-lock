package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.spec.execute.AbstractLockHandle;
import org.redisson.api.RLock;

/**
 * Redisson 锁释放凭据，由 RedissonLockReleaser 实现释放与持有判定。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class RedissonLockHandle extends AbstractLockHandle {

    private final RLock delegate;

    RedissonLockHandle(RLock delegate, String identity) {
        super(identity);
        this.delegate = delegate;
    }

    RLock delegate() {
        return delegate;
    }
}
