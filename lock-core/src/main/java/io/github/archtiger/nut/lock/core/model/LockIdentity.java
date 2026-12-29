package io.github.archtiger.nut.lock.core.model;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;

import java.util.List;
import java.util.Objects;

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
        StringUtil.requireNamespace(namespace);
        Objects.requireNonNull(parts, "parts must not be null");
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("parts must not be empty");
        }
        for (int i = 0; i < parts.size(); i++) {
            StringUtil.requireNonEmpty(parts.get(i), "parts[" + i + "] must not be null or empty");
            if (parts.get(i).contains(LockConstant.KEY_PART_SEPARATOR)) {
                throw new IllegalArgumentException("parts[" + i + "] must not contain separator");
            }
        }
        parts = List.copyOf(parts);
    }

    /**
     * 返回按框架分隔符拼接并压缩后的 key 片段摘要，供后端组装实际存储 key。
     */
    public String compressedParts() {
        return StringUtil.compress(joinParts());
    }

    private String joinParts() {
        return String.join(LockConstant.KEY_PART_SEPARATOR, parts);
    }
}
