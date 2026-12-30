package io.github.archtiger.nut.lock.redisson;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;

/**
 * Redis 锁 key 格式化器：全局前缀与 namespace 明文便于按业务域排查，parts 拼接后经 XXH3-128 压缩为定长 key。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class RedissonKeyFormatter implements LockKeyFormatter {

    @Override
    public String format(LockIdentity identity) {
        return LockConstant.KEY_PREFIX + ":" + identity.namespace() + ":" + identity.compressedParts();
    }
}
