package io.github.archtiger.nut.lock.core.model;

import java.util.List;
import java.util.Objects;

/**
 * 一次加锁请求，后端消费的最小单元。
 *
 * @param identities 锁的身份标识列表，顺序即获取顺序
 * @param properties 锁的超时与过期属性
 * @author LiXin
 * @since 2026/12/28
 */
public record LockRequest(
        List<LockIdentity> identities,
        LockProperties properties
) {
    public LockRequest {
        if (identities == null || identities.isEmpty()) {
            throw new IllegalArgumentException("LockRequest requires at least one identity");
        }
        for (LockIdentity identity : identities) {
            Objects.requireNonNull(identity, "identities must not contain null");
        }
        identities = List.copyOf(identities);
        Objects.requireNonNull(properties, "properties must not be null");
    }

    /**
     * 创建加锁请求构建器。
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 是否联锁。identities.size() == 1 为单锁，> 1 为联锁。
     */
    public boolean isMultiLock() {
        return identities.size() > 1;
    }

    /**
     * 加锁请求构建器。
     *
     * @author LiXin
     * @since 2026/12/29
     */
    public static final class Builder {
        private List<LockIdentity> identities;
        private LockProperties properties;

        private Builder() {
        }

        public Builder identities(List<LockIdentity> identities) {
            this.identities = identities;
            return this;
        }

        public Builder properties(LockProperties properties) {
            this.properties = properties;
            return this;
        }

        public LockRequest build() {
            return new LockRequest(identities, properties);
        }
    }
}
