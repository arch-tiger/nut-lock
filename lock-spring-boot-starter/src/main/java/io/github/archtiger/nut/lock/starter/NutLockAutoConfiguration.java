package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.curator.CuratorLockAcquirer;
import io.github.archtiger.nut.lock.redisson.RedissonLockAcquirer;
import org.apache.curator.framework.CuratorFramework;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

/**
 * 根据 plant-zen.nut.lock.backend 条件装配 LockAcquirer Bean；所选后端模块缺失时启动报错提示依赖。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@AutoConfiguration
@EnableConfigurationProperties(NutLockProperties.class)
public class NutLockAutoConfiguration {

    private static final String REDISSON_ACQUIRER_CLASS = "io.github.archtiger.nut.lock.redisson.RedissonLockAcquirer";
    private static final String CURATOR_ACQUIRER_CLASS = "io.github.archtiger.nut.lock.curator.CuratorLockAcquirer";

    /**
     * 校验 backend 取值与后端模块是否就绪，缺失时快速失败并给出模块名。
     */
    public NutLockAutoConfiguration(NutLockProperties properties) {
        String backend = properties.getBackend();
        if (NutLockProperties.BACKEND_REDIS.equals(backend)) {
            requireModule(backend, REDISSON_ACQUIRER_CLASS, "lock-redisson");
        } else if (NutLockProperties.BACKEND_ZOOKEEPER.equals(backend)) {
            requireModule(backend, CURATOR_ACQUIRER_CLASS, "lock-curator");
        } else if (!NutLockProperties.BACKEND_MEMORY.equals(backend)) {
            throw new IllegalStateException("plant-zen.nut.lock.backend must be 'redis', 'zookeeper' or 'memory', but was: " + backend);
        }
    }

    private static void requireModule(String backend, String className, String module) {
        if (!ClassUtils.isPresent(className, ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=" + backend + " requires module " + module + " on classpath");
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({RedissonLockAcquirer.class, RedissonClient.class})
    @ConditionalOnBean(RedissonClient.class)
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "redis")
    static class RedisConfiguration {

        @Bean
        LockAcquirer redisLockAcquirer(ApplicationContext context) {
            return new RedissonLockAcquirer(context.getBean(RedissonClient.class));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({CuratorLockAcquirer.class, CuratorFramework.class})
    @ConditionalOnBean(CuratorFramework.class)
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "zookeeper")
    static class CuratorConfiguration {

        @Bean
        LockAcquirer curatorLockAcquirer(ApplicationContext context) {
            return new CuratorLockAcquirer(context.getBean(CuratorFramework.class));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(InMemoryLockAcquirer.class)
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "memory")
    static class MemoryConfiguration {

        @Bean
        LockAcquirer memoryLockAcquirer() {
            return new InMemoryLockAcquirer();
        }
    }
}
