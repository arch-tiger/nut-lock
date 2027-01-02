package io.github.archtiger.nut.lock.starter.autoconfigure;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * starter 后端选择、全局默认时长与锁 key 前缀配置，通过 plant-zen.nut.lock 前缀绑定。
 * timeout / expire 初值取框架兜底常量，配置 {@code <= 0} 时同样由框架默认常量兜底；
 * keyPrefix 空白时由框架默认前缀兜底。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Setter
@Getter
@ConfigurationProperties(prefix = "plant-zen.nut.lock")
public class NutLockProperties {

    public static final String BACKEND_REDIS = "redis";
    public static final String BACKEND_ZOOKEEPER = "zookeeper";
    public static final String BACKEND_MEMORY = "memory";

    private String backend = BACKEND_MEMORY;
    /**
     * 全局默认获取锁超时时间（毫秒），{@code <= 0} 回退框架兜底常量。
     */
    private long timeout = LockConstant.DEFAULT_TIMEOUT;
    /**
     * 全局默认锁过期时间（毫秒），{@code <= 0} 回退框架兜底常量。
     */
    private long expire = LockConstant.DEFAULT_EXPIRE;
    /**
     * 锁 key 全局前缀，空白回退框架兜底常量。
     */
    private String keyPrefix = LockConstant.KEY_PREFIX;

}
