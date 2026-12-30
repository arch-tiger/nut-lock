package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;

/**
 * 进程内锁 key 格式化器：全局前缀、namespace 明文、parts 压缩摘要按冒号拼接。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class InMemoryKeyFormatter implements LockKeyFormatter {

    @Override
    public String format(LockIdentity identity) {
        return LockConstant.KEY_PREFIX + ":" + identity.namespace() + ":" + identity.compressedParts();
    }
}
