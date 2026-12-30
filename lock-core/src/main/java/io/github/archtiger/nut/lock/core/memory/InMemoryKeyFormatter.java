package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;

/**
 * 内存锁 key 格式化器：namespace 保持明文，parts 压缩摘要作为定长后缀。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class InMemoryKeyFormatter implements LockKeyFormatter {

    @Override
    public String format(LockIdentity identity) {
        return identity.namespace() + ":" + identity.compressedParts();
    }
}
