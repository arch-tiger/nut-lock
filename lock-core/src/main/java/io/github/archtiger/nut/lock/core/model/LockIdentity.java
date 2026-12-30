package io.github.archtiger.nut.lock.core.model;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;
import lombok.Builder;

import java.util.List;
import java.util.Objects;

/**
 * 分布式锁的逻辑身份标识：namespace 与原始 key 片段列表，由构造器校验并派生压缩摘要，后端据此组装实际 key。
 * <p>
 * {@code compressedParts} 由构造器派生，使用 builder 时无需传入。
 *
 * @param namespace       锁命名空间，用于隔离不同业务域
 * @param parts           命名空间内的原始 key 片段列表，由 KeyPartsCalculator 产出，未拼接
 * @param compressedParts 片段按框架分隔符拼接后的压缩摘要，由构造器从 parts 派生
 * @author LiXin
 * @since 2026/12/28
 */
@Builder
public record LockIdentity(
        String namespace,
        List<String> parts,
        String compressedParts
) {
    public LockIdentity {
        StringUtil.requireNamespace(namespace);
        Objects.requireNonNull(parts, "parts must not be null");
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("parts must not be empty");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            String element = parts.get(i);
            if (element == null || element.isEmpty()) {
                throw new IllegalArgumentException("parts[" + i + "] must not be null or empty");
            }
            if (element.contains(LockConstant.KEY_PART_SEPARATOR)) {
                throw new IllegalArgumentException("parts[" + i + "] must not contain separator");
            }
            if (i > 0) {
                sb.append(LockConstant.KEY_PART_SEPARATOR);
            }
            sb.append(element);
        }
        parts = List.copyOf(parts);
        compressedParts = StringUtil.compress(sb.toString());
    }

    /**
     * 由 namespace 与原始 key 片段构造锁身份，压缩摘要在规范构造器内派生。
     */
    public LockIdentity(String namespace, List<String> parts) {
        this(namespace, parts, null);
    }
}
