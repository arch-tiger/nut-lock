package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * starter 后端选择与默认时长配置，通过 plant-zen.nut.lock 前缀绑定。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@ConfigurationProperties(prefix = "plant-zen.nut.lock")
public class NutLockProperties {

    public static final String BACKEND_REDIS = "redis";
    public static final String BACKEND_ZOOKEEPER = "zookeeper";
    public static final String BACKEND_MEMORY = "memory";

    private String backend = BACKEND_MEMORY;
    private long timeout = LockConstant.DEFAULT_TIMEOUT;
    private long expire = LockConstant.DEFAULT_EXPIRE;
    private boolean fencingEnabled = false;

    public String getBackend() {
        return backend;
    }

    public void setBackend(String backend) {
        this.backend = backend;
    }

    public long getTimeout() {
        return timeout;
    }

    public void setTimeout(long timeout) {
        this.timeout = timeout;
    }

    public long getExpire() {
        return expire;
    }

    public void setExpire(long expire) {
        this.expire = expire;
    }

    public boolean isFencingEnabled() {
        return fencingEnabled;
    }

    public void setFencingEnabled(boolean fencingEnabled) {
        this.fencingEnabled = fencingEnabled;
    }
}
