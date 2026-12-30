package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockReleaser;
import io.github.archtiger.nut.lock.curator.CuratorKeyFormatter;
import io.github.archtiger.nut.lock.curator.CuratorLockExecutor;
import io.github.archtiger.nut.lock.curator.CuratorLockReleaser;
import io.github.archtiger.nut.lock.redisson.RedissonKeyFormatter;
import io.github.archtiger.nut.lock.redisson.RedissonLockExecutor;
import io.github.archtiger.nut.lock.redisson.RedissonLockReleaser;
import lombok.extern.slf4j.Slf4j;
import org.apache.curator.framework.CuratorFramework;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RedissonClient;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

import static io.github.archtiger.nut.lock.starter.NutLockProperties.*;

/**
 * 根据 plant-zen.nut.lock.backend 条件装配 LockAcquirer Bean；所选后端模块或客户端 Bean 缺失时启动报错提示依赖。
 * 客户端通过 {@link ApplicationContext} 获取，避免库代码对应用侧 Bean 的静态注入告警。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(NutLockProperties.class)
public class NutLockAutoConfiguration {

    private static final String REDISSON_EXECUTOR_CLASS = "io.github.archtiger.nut.lock.redisson.RedissonLockExecutor";
    private static final String CURATOR_EXECUTOR_CLASS = "io.github.archtiger.nut.lock.curator.CuratorLockExecutor";

    /**
     * 校验 backend 取值与后端模块是否就绪，缺失时快速失败并给出模块名。
     */
    public NutLockAutoConfiguration(NutLockProperties properties) {
        String backend = properties.getBackend();
        switch (backend == null ? "" : backend) {
            case BACKEND_REDIS -> requireModule(backend, REDISSON_EXECUTOR_CLASS, "lock-redisson");
            case BACKEND_ZOOKEEPER -> requireModule(backend, CURATOR_EXECUTOR_CLASS, "lock-curator");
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
     * 在 Bean 实例化阶段取客户端，缺失时抛出带 backend 与客户端类名的异常，避免依赖自动配置顺序。
     */
    private static <T> T requireClientBean(ApplicationContext context, Class<T> type, String backend) {
        try {
            return context.getBean(type);
        } catch (NoSuchBeanDefinitionException e) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=" + backend
                    + " requires a " + type.getSimpleName() + " bean");
        }
    }

    /**
     * 自动注册容器内所有 {@link io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition} Bean 到锁定义缓存。
     */
    @Bean
    LockDefinitionRegistrar lockDefinitionRegistrar() {
        return new LockDefinitionRegistrar();
    }

    /**
     * 编程式加锁的 Bean 形态：绑定当前后端三层组件，业务侧直接注入使用。
     */
    @Bean
    NutLockOperations nutLockOperations(LockLayers layers) {
        return new NutLockOperations(layers);
    }

    /**
     * Redis 后端装配：backend=redis 且存在 Redisson 模块，缺少 RedissonClient Bean 时启动报错。
     *
     * @author LiXin
     * @since 2026/12/28
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({RedissonLockExecutor.class, RedissonClient.class})
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "redis")
    static class RedisConfiguration {

        @Bean
        LockLayers redisLockLayers(ApplicationContext context) {
            RedissonClient client = requireClientBean(context, RedissonClient.class, BACKEND_REDIS);
            return new LockLayers(new RedissonKeyFormatter(), new RedissonLockExecutor(client), new RedissonLockReleaser());
        }
    }

    /**
     * ZooKeeper 后端装配：backend=zookeeper 且存在 Curator 模块，缺少 CuratorFramework Bean 时启动报错。
     *
     * @author LiXin
     * @since 2026/12/28
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({CuratorLockExecutor.class, CuratorFramework.class})
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "zookeeper")
    static class CuratorConfiguration {

        @Bean
        LockLayers curatorLockLayers(ApplicationContext context) {
            CuratorFramework client = requireClientBean(context, CuratorFramework.class, BACKEND_ZOOKEEPER);
            return new LockLayers(new CuratorKeyFormatter(), new CuratorLockExecutor(client), new CuratorLockReleaser());
        }
    }

    /**
     * 内存后端条件装配：backend=memory 时提供进程内三层组件。
     *
     * @author LiXin
     * @since 2026/12/28
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(InMemoryLockExecutor.class)
    @ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "memory", matchIfMissing = true)
    static class MemoryConfiguration {

        @Bean
        LockLayers memoryLockLayers() {
            InMemoryLockExecutor executor = new InMemoryLockExecutor();
            return new LockLayers(new InMemoryKeyFormatter(), executor, new InMemoryLockReleaser());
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
        NutLockAspect nutLockAspect(LockLayers layers, NutLockProperties properties) {
            return new NutLockAspect(layers, properties);
        }
    }
}
