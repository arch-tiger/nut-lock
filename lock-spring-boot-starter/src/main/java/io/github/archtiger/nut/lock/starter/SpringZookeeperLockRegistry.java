package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.zookeeper.CuratorMutexRegistry;
import io.github.archtiger.nut.lock.zookeeper.InterProcessLockRegistry;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.springframework.context.ApplicationContext;
import org.springframework.util.ClassUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

/**
 * 选择 ZooKeeper 锁实例注册表：容器声明 Spring ZookeeperLockRegistry Bean 时复用其缓存，否则使用 Curator 自研缓存。
 * 以类名字符串与反射访问 Spring Integration，避免 starter 编译期依赖 spring-integration-zookeeper。
 *
 * @author LiXin
 * @since 2027/1/1
 */
final class SpringZookeeperLockRegistry {

    private static final String REGISTRY_CLASS = "org.springframework.integration.zookeeper.lock.ZookeeperLockRegistry";

    private SpringZookeeperLockRegistry() {
    }

    /**
     * 按容器内容选择注册表；Spring Integration 缺失或容器无注册表 Bean 时回退自研缓存。
     */
    @SuppressWarnings("unchecked")
    static InterProcessLockRegistry resolve(ApplicationContext context, CuratorFramework client) {
        InterProcessLockRegistry fallback = new CuratorMutexRegistry(client);
        ClassLoader classLoader = ClassUtils.getDefaultClassLoader();
        if (!ClassUtils.isPresent(REGISTRY_CLASS, classLoader)) {
            return fallback;
        }
        try {
            Class<Object> registryType = (Class<Object>) ClassUtils.forName(REGISTRY_CLASS, classLoader);
            Object registry = context.getBeanProvider(registryType).getIfAvailable();
            return registry == null ? fallback
                    : new SpringRegistryAdapter(registry, registryType.getMethod("obtain", Object.class));
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            throw new IllegalStateException("Cannot access Spring ZookeeperLockRegistry", e);
        }
    }

    private record SpringRegistryAdapter(Object registry, Method obtainMethod) implements InterProcessLockRegistry {

        @Override
        public InterProcessLock obtain(String path) {
            try {
                return new SpringLockAdapter((Lock) obtainMethod.invoke(registry, path));
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException("Cannot obtain lock from Spring ZookeeperLockRegistry", cause);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot obtain lock from Spring ZookeeperLockRegistry", e);
            }
        }
    }

    private static final class SpringLockAdapter implements InterProcessLock {

        private final Lock delegate;
        private volatile boolean acquiredInProcess;

        private SpringLockAdapter(Lock delegate) {
            this.delegate = delegate;
        }

        @Override
        public void acquire() throws Exception {
            delegate.lock();
            acquiredInProcess = true;
        }

        @Override
        public boolean acquire(long time, TimeUnit unit) throws Exception {
            boolean acquired = delegate.tryLock(time, unit);
            acquiredInProcess = acquiredInProcess || acquired;
            return acquired;
        }

        @Override
        public void release() throws Exception {
            try {
                delegate.unlock();
            } finally {
                acquiredInProcess = false;
            }
        }

        @Override
        public boolean isAcquiredInThisProcess() {
            return acquiredInProcess;
        }
    }
}
