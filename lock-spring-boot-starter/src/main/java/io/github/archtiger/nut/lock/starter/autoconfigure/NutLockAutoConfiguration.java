package io.github.archtiger.nut.lock.starter.autoconfigure;

import io.github.archtiger.nut.lock.starter.aop.NutLockAspect;
import io.github.archtiger.nut.lock.starter.registry.LockDefinitionRegistrar;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.ClassUtils;

import static io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties.*;

/**
 * starter 主装配：校验 plant-zen.nut.lock.backend 取值与所选后端模块是否就绪，
 * 并装配 @NutLock 切面与锁定义自动注册；各后端组件装配由 adapter 包下的 AutoConfiguration 完成。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(NutLockProperties.class)
public class NutLockAutoConfiguration {

    private static final String REDISSON_EXECUTOR_CLASS = "io.github.archtiger.nut.lock.redis.RedissonLockExecutor";
    private static final String CURATOR_EXECUTOR_CLASS = "io.github.archtiger.nut.lock.zookeeper.CuratorLockExecutor";

    /**
     * 校验 backend 取值与后端模块是否就绪，缺失时快速失败并给出模块名。
     */
    public NutLockAutoConfiguration(NutLockProperties properties) {
        String backend = properties.getBackend();
        switch (backend == null ? "" : backend) {
            case BACKEND_REDIS -> requireModule(backend, REDISSON_EXECUTOR_CLASS, "lock-redis");
            case BACKEND_ZOOKEEPER -> requireModule(backend, CURATOR_EXECUTOR_CLASS, "lock-zookeeper");
            case BACKEND_MEMORY -> {
            }
            default ->
                    throw new IllegalStateException("plant-zen.nut.lock.backend must be 'redis', 'zookeeper' or 'memory', but was: " + backend);
        }
        log.info("NutLock backend initialized: {}", backend);
    }

    @Bean
    @ConditionalOnClass(AopConfigUtils.class)
    NutLockAspect nutLockAspect(NutLockProperties properties, NutLockComponents components) {
        return new NutLockAspect(properties, components);
    }

    @Bean
    LockDefinitionRegistrar lockDefinitionRegistrar() {
        return new LockDefinitionRegistrar();
    }

    /**
     * 以类名字符串探测后端模块，避免 starter 直接引用 optional 依赖导致类加载失败。
     */
    private static void requireModule(String backend, String className, String module) {
        if (!ClassUtils.isPresent(className, ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=" + backend + " requires module " + module + " on classpath");
        }
    }
}
