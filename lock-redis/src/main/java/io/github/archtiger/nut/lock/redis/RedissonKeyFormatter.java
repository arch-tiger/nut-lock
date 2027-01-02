package io.github.archtiger.nut.lock.redis;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.AbstractLockKeyFormatter;

/**
 * Redis 锁 key 格式化器：全局前缀与 namespace 明文便于按业务域排查，parts 拼接后经 XXH3-128 压缩为定长 key。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class RedissonKeyFormatter extends AbstractLockKeyFormatter {

    public RedissonKeyFormatter() {
        this(LockConstant.KEY_PREFIX);
    }

    /**
     * @param keyPrefix key 前缀，{@code null} 或空白时回退 {@link LockConstant#KEY_PREFIX}
     */
    public RedissonKeyFormatter(String keyPrefix) {
        super(keyPrefix);
    }

    @Override
    public String format(LockIdentity identity) {
        return keyPrefix() + ":" + identity.namespace() + ":" + identity.compressedParts();
    }
}
