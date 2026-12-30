package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.redisson.api.RedissonClient;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 基于 Redisson 的执行层：按单锁信息组装延迟加锁的分布式锁，lock 时才获取 RLock。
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
    public DistributedLock execute(List<LockInfo> infos) {
        if (infos == null || infos.isEmpty()) {
            throw new IllegalArgumentException("LockExecutor requires at least one lock info");
        }
        List<String> keys = infos.stream().map(LockInfo::key).toList();
        String description = infos.stream().map(LockInfo::description).collect(Collectors.joining(","));
        return new RedissonDistributedLock(redisson, keys,
                infos.get(0).properties().timeout(), infos.get(0).properties().expire(),
                description);
    }
}
