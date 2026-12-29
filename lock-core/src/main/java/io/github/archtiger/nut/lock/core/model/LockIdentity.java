package io.github.archtiger.nut.lock.core.model;

import java.util.List;

/**
 * 分布式锁的身份标识：namespace 与原始 key 片段列表，由后端实现自行组装与压缩。
 *
 * @param namespace 锁命名空间，用于隔离不同业务域
 * @param parts     命名空间内的原始 key 片段列表，由 KeyCalculator 产出，未拼接
 * @author LiXin
 * @since 2026/12/28
 */
public record LockIdentity(
        String namespace,
        List<String> parts
) {
    public LockIdentity {
        parts = List.copyOf(parts);
    }
}
