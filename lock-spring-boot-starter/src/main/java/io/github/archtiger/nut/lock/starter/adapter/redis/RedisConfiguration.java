package io.github.archtiger.nut.lock.starter.adapter.redis;

import io.github.archtiger.nut.lock.redis.RedissonKeyFormatter;
import io.github.archtiger.nut.lock.redis.RedissonLockExecutor;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockComponents;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * Redis 后端装配：backend=redis 且存在 Redisson 模块，缺少 RedissonClient Bean 时启动报错。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@AutoConfiguration
@ConditionalOnClass({RedissonLockExecutor.class, RedissonClient.class})
@ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "redis")
public class RedisConfiguration {

    @Bean
    NutLockComponents redisNutLockComponents(ApplicationContext context, NutLockProperties properties) {
        RedissonClient client = requireClientBean(context);
        return new NutLockComponents(
                new RedissonKeyFormatter(properties.getKeyPrefix()),
                new RedissonLockExecutor(client)
        );
    }

    /**
     * 在 Bean 实例化阶段取客户端，缺失时抛出带 backend 与客户端类名的异常，避免依赖自动配置顺序。
     */
    private static RedissonClient requireClientBean(ApplicationContext context) {
        try {
            return context.getBean(RedissonClient.class);
        } catch (NoSuchBeanDefinitionException e) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=redis requires a RedissonClient bean");
        }
    }
}
