package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.zookeeper.CuratorMutexRegistry;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.integration.zookeeper.lock.ZookeeperLockRegistry;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SpringZookeeperLockRegistry 的注册表选择与 Spring ZkLock 适配测试。
 *
 * @author LiXin
 * @since 2027/1/1
 */
class SpringZookeeperLockRegistryTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NutLockAutoConfiguration.class))
            .withPropertyValues("plant-zen.nut.lock.backend=zookeeper")
            .withBean(CuratorFramework.class, () -> stub(CuratorFramework.class));

    @Test
    @DisplayName("选择zookeeper且无Spring注册表Bean时使用自研缓存")
    void usesCustomRegistryWithoutSpringBeanForZookeeperBackend() {
        contextRunner.run(context -> assertThat(SpringZookeeperLockRegistry.resolve(context, stub(CuratorFramework.class)))
                .isInstanceOf(CuratorMutexRegistry.class));
    }

    @Test
    @DisplayName("选择zookeeper且存在Spring注册表Bean时复用该缓存")
    void reusesSpringRegistryBeanForZookeeperBackend() {
        List<String> obtained = new ArrayList<>();
        ZookeeperLockRegistry springRegistry = registryRecording(obtained, new LockStub(() -> true));
        contextRunner
                .withBean(ZookeeperLockRegistry.class, () -> springRegistry)
                .run(context -> {
                    context.getBean(NutLockComponents.class).executor().execute(
                            new LockBundle(List.of(new LockItem("/nut_lock/test/k1", "plan")),
                                    new LockProperties(3000, 30000), "plan"));
                    assertThat(obtained).containsExactly("/nut_lock/test/k1");
                });
    }

    @Test
    @DisplayName("Spring锁适配器透传获取超时结果")
    void propagatesAcquireTimeoutThroughSpringLockAdapter() throws Exception {
        InterProcessLock adapted = adapter(new LockStub(() -> false));

        assertThat(adapted.acquire(100, TimeUnit.MILLISECONDS)).isFalse();
    }

    @Test
    @DisplayName("Spring锁适配器原样透传中断异常")
    void propagatesInterruptedExceptionThroughSpringLockAdapter() {
        InterProcessLock adapted = adapter(new LockStub(() -> {
            throw new InterruptedException();
        }));

        assertThatThrownBy(() -> adapted.acquire(100, TimeUnit.MILLISECONDS))
                .isInstanceOf(InterruptedException.class);
    }

    private static InterProcessLock adapter(Lock lock) {
        StaticApplicationContext context = new StaticApplicationContext();
        context.registerBean(CuratorFramework.class, () -> stub(CuratorFramework.class));
        context.registerBean(ZookeeperLockRegistry.class,
                () -> registryRecording(new ArrayList<>(), lock));
        context.refresh();
        return SpringZookeeperLockRegistry.resolve(context, stub(CuratorFramework.class))
                .obtain("/nut_lock/test/k1");
    }

    private static ZookeeperLockRegistry registryRecording(List<String> obtained, Lock lock) {
        return new ZookeeperLockRegistry(stub(CuratorFramework.class)) {
            @Override
            public Lock obtain(Object lockKey) {
                obtained.add(String.valueOf(lockKey));
                return lock;
            }
        };
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> null));
    }

    @FunctionalInterface
    private interface TryLockBehavior {
        boolean tryLock() throws InterruptedException;
    }

    private record LockStub(TryLockBehavior behavior) implements Lock {

        @Override
        public void lock() {
        }

        @Override
        public void lockInterruptibly() {
        }

        @Override
        public boolean tryLock() {
            try {
                return behavior.tryLock();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        @Override
        public boolean tryLock(long time, TimeUnit unit) throws InterruptedException {
            return behavior.tryLock();
        }

        @Override
        public void unlock() {
        }

        @Override
        public Condition newCondition() {
            throw new UnsupportedOperationException();
        }
    }
}
