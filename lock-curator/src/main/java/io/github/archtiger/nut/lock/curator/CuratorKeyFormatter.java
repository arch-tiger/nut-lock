package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;

/**
 * ZooKeeper 锁 key 格式化器：namespace 与压缩摘要作为两级路径节点。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public class CuratorKeyFormatter implements LockKeyFormatter {

    @Override
    public String format(LockIdentity identity) {
        return "/" + identity.namespace() + "/" + identity.compressedParts();
    }
}
