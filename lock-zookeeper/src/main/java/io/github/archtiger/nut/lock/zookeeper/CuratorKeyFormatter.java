package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.AbstractLockKeyFormatter;

/**
 * ZooKeeper 锁 key 格式化器：全局前缀、namespace 与压缩摘要作为三级路径节点。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorKeyFormatter extends AbstractLockKeyFormatter {

    public CuratorKeyFormatter() {
        this(LockConstant.KEY_PREFIX);
    }

    /**
     * @param keyPrefix key 前缀，{@code null} 或空白时回退 {@link LockConstant#KEY_PREFIX}
     */
    public CuratorKeyFormatter(String keyPrefix) {
        super(keyPrefix);
    }

    @Override
    public String format(LockIdentity identity) {
        return "/" + keyPrefix() + "/" + identity.namespace() + "/" + identity.compressedParts();
    }
}
