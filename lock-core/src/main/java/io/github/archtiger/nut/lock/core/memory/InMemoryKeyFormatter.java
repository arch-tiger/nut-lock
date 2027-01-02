package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.AbstractLockKeyFormatter;

/**
 * 进程内锁 key 格式化器：全局前缀、namespace 明文、parts 压缩摘要按冒号拼接。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class InMemoryKeyFormatter extends AbstractLockKeyFormatter {

    public InMemoryKeyFormatter() {
        this(LockConstant.KEY_PREFIX);
    }

    /**
     * @param keyPrefix key 前缀，{@code null} 或空白时回退 {@link LockConstant#KEY_PREFIX}
     */
    public InMemoryKeyFormatter(String keyPrefix) {
        super(keyPrefix);
    }

    @Override
    public String format(LockIdentity identity) {
        return keyPrefix() + ":" + identity.namespace() + ":" + identity.compressedParts();
    }
}
