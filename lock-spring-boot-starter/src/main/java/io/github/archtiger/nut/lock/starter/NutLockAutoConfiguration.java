package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.curator.CuratorLockAcquirer;
import io.github.archtiger.nut.lock.redisson.RedissonLockAcquirer;
import org.apache.curator.framework.CuratorFramework;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

import static io.github.archtiger.nut.lock.starter.NutLockProperties.*;

/**
 * 根据 plant-zen.nut.lock.backend 条件装配 LockAcquirer Bean；所选后端模块缺失时启动报错提示依赖。
 * 客户端通过 {@link ApplicationContext} 获取，避免库代码对应用侧 Bean 的静态注入告警。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@AutoConfiguration
@EnableConfigurationProperties(NutLockProperties.class)
public class NutLockAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(NutLockAutoConfiguration.class);

    private static final String REDISSON_ACQUIRER_CLASS = "io.github.archtiger.nut.lock.redisson.RedissonLockAcquirer";
    private static final String CURATOR_ACQUIRER_CLASS = "io.github.archtiger.nut.lock.curator.CuratorLockAcquirer";

    /**
     * 校验 backend 取值与后端模块是否就绪，缺失时快速失败并给出模块名。
     */
    public NutLockAutoConfiguration(NutLockProperties properties) {
        String backend = properties.getBackend();
        switch (backend) {
            case BACKEND_REDIS -> requireModule(backend, REDISSON_ACQUIRER_CLASS, "lock-redisson");
            case BACKEND_ZOOKEEPER -> requireModule(backend, CURATOR_ACQUIRER_CLASS, "lock-curator");
            case BACKEND_MEMORY -> {
            }
            default ->
                    throw new IllegalStateException("plant-zen.nut.lock.backend must be 'redis', 'zookeeper' or 'memory', but was: " + backend);
        }
        log.info("NutLock backend initialized: {}", backend);
    }

    /**
     * 以类名字符串探测后端模块，避免 starter 直接引用 optional 依赖导致类加载失败。
     */
    private static void requireModule(String backend, String className, String module) {
        if (!ClassUtils.isPresent(className, ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=" + backend + " requires module " + module + " on classpath");
        }
    }

    /**
     * 自动注册容器内所有 {@link io.github.archtiger.nut.lock.core.spec.LockDefinition} Bean 到锁定义缓存。
     */
    @Bean
    LockDefinitionRegistrar lockDefinitionRegistrar() {
        return new LockDefinitionRegistrar();
    }

    /**
     * Redis 后端条件装配：backend=redis 且存在 Redisson 模块与 RedissonClient Bean。
     *
     * @author LiXin
     * @since 2026/12/28
     */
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

    /**
     * ZooKeeper 后端条件装配：backend=zookeeper 且存在 Curator 模块与 CuratorFramework Bean。
     *
     * @author LiXin
     * @since 2026/12/28
     */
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

    /**
     * 内存后端条件装配：backend=memory 时提供进程内锁获取器。
     *
     * @author LiXin
     * @since 2026/12/28
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(InMemoryLockAcquirer.class)
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "memory", matchIfMissing = true)
    static class MemoryConfiguration {

        @Bean
        LockAcquirer memoryLockAcquirer() {
            return new InMemoryLockAcquirer();
        }
    }

    /**
     * AOP 条件装配：classpath 含 AspectJ 与 spring-aop 时注册 @NutLock 切面。
     *
     * @author LiXin
     * @since 2026/12/29
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({Aspect.class, AopConfigUtils.class})
    static class AopConfiguration {

        @Bean
        NutLockAspect nutLockAspect(ApplicationContext context, NutLockProperties properties) {
            LockAcquirer acquirer = context.getBeanProvider(LockAcquirer.class).getIfAvailable();
            if (acquirer == null) {
                String clientHint = switch (properties.getBackend()) {
                    case BACKEND_REDIS -> "RedissonClient";
                    case BACKEND_ZOOKEEPER -> "CuratorFramework";
                    default -> "no LockAcquirer";
                };
                throw new IllegalStateException(
                        "plant-zen.nut.lock.backend=" + properties.getBackend()
                                + " but no LockAcquirer bean found. Ensure the client bean (" + clientHint + ") is configured.");
            }
            return new NutLockAspect(acquirer, properties);
        }
    }
}
