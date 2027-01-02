package io.github.archtiger.nut.lock.starter.adapter.zookeeper;

import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockComponents;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties;
import io.github.archtiger.nut.lock.zookeeper.CuratorKeyFormatter;
import io.github.archtiger.nut.lock.zookeeper.CuratorLockExecutor;
import io.github.archtiger.nut.lock.zookeeper.CuratorMutexRegistry;
import io.github.archtiger.nut.lock.zookeeper.InterProcessLockRegistry;
import org.apache.curator.framework.CuratorFramework;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * ZooKeeper 后端装配：backend=zookeeper 且存在 Curator 模块，缺少 CuratorFramework Bean 时启动报错。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@AutoConfiguration
@ConditionalOnClass({CuratorLockExecutor.class, CuratorFramework.class})
@ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "zookeeper")
public class ZookeeperConfiguration {

    /**
     * 注册 Curator 自研有界 LRU 注册表 Bean 供 {@link CuratorLockExecutor} 使用。
     */
    @Bean
    InterProcessLockRegistry curatorMutexRegistry(ApplicationContext context) {
        return new CuratorMutexRegistry(requireClientBean(context));
    }

    @Bean
    NutLockComponents curatorNutLockComponents(InterProcessLockRegistry curatorInterProcessLockRegistry,
                                               NutLockProperties properties) {
        return new NutLockComponents(
                new CuratorKeyFormatter(properties.getKeyPrefix()),
                new CuratorLockExecutor(curatorInterProcessLockRegistry)
        );
    }

    /**
     * 在 Bean 实例化阶段取客户端，缺失时抛出带 backend 与客户端类名的异常，避免依赖自动配置顺序。
     */
    private static CuratorFramework requireClientBean(ApplicationContext context) {
        try {
            return context.getBean(CuratorFramework.class);
        } catch (NoSuchBeanDefinitionException e) {
            throw new IllegalStateException("plant-zen.nut.lock.backend=zookeeper requires a CuratorFramework bean");
        }
    }
}
