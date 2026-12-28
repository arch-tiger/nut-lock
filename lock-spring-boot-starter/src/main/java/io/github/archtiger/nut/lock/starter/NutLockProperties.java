package io.github.archtiger.nut.lock.starter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * starter 后端选择配置，通过 plant-zen.nut.lock.backend 指定 redis、zookeeper 或 memory。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@ConfigurationProperties(prefix = "plant-zen.nut.lock")
public class NutLockProperties {

    public static final String BACKEND_REDIS = "redis";
    public static final String BACKEND_ZOOKEEPER = "zookeeper";
    public static final String BACKEND_MEMORY = "memory";

    private String backend;

    public String getBackend() {
        return backend;
    }

    public void setBackend(String backend) {
        this.backend = backend;
    }
}
