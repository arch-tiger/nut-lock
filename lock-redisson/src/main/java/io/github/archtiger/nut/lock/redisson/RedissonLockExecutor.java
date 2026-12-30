package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.redisson.api.RedissonClient;

import java.util.List;

/**
 * 基于 Redisson 的执行层：按锁计算产物组装延迟加锁的分布式锁，lock 时才获取 RLock。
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
    public DistributedLock execute(LockBundle bundle) {
        if (bundle == null) {
            throw new IllegalArgumentException("LockExecutor requires a lock bundle");
        }
        List<String> keys = bundle.items().stream().map(LockItem::key).toList();
        return new RedissonDistributedLock(
                redisson,
                keys,
                bundle.properties().timeout(),
                bundle.properties().expire(),
                bundle.planText()
        );
    }
}
