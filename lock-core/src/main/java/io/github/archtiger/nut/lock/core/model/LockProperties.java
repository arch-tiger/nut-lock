package io.github.archtiger.nut.lock.core.model;

/**
 * 分布式锁统一属性，适用于 Redis 与 ZooKeeper 后端，时长单位毫秒。
 *
 * @param timeout 获取锁的超时时间，超时则获取失败；{@code <= 0} 时按默认超时时间处理
 * @param expire  锁的过期时间，到期强制释放；{@code <= 0} 时按默认过期时间处理
 * @author LiXin
 * @since 2026/12/28
 */
public record LockProperties(
        long timeout,
        long expire
) {
    /**
     * 创建锁属性构建器。
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 锁属性构建器。
     *
     * @author LiXin
     * @since 2026/12/29
     */
    public static final class Builder {
        private long timeout;
        private long expire;

        private Builder() {
        }

        public Builder timeout(long timeout) {
            this.timeout = timeout;
            return this;
        }

        public Builder expire(long expire) {
            this.expire = expire;
            return this;
        }

        public LockProperties build() {
            return new LockProperties(timeout, expire);
        }
    }
}
