package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * CuratorLockExecutor 与 CuratorDistributedLock 的注册表注入、联锁与持有判定测试。
 *
 * @author LiXin
 * @since 2027/1/1
 */
class CuratorLockExecutorTest {

    @Test
    @DisplayName("执行层按注入注册表路径取锁且延迟获取")
    void obtainsLockByPathFromInjectedRegistryLazily() {
        List<String> obtained = new ArrayList<>();
        FakeLock lock = new FakeLock("k1", new ArrayList<>());
        CuratorLockExecutor executor = new CuratorLockExecutor(path -> {
            obtained.add(path);
            return lock;
        });

        DistributedLock distributedLock = executor.execute(bundle(new LockItem("k1", "d1")));

        assertThat(obtained).containsExactly("k1");
        assertThat(lock.events).isEmpty();
        assertThat(distributedLock.isHeldByCurrentThread()).isFalse();
    }

    @Test
    @DisplayName("自研注册表对同路径复用锁实例")
    void reusesLockInstanceForSamePathInCustomRegistry() {
        CuratorMutexRegistry registry = new CuratorMutexRegistry(stub(CuratorFramework.class));

        InterProcessLock first = registry.obtain("/nut_lock/test/k1");
        InterProcessLock second = registry.obtain("/nut_lock/test/k1");

        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("单锁获取后判定持有并在释放后清除状态")
    void tracksHeldStateAcrossAcquireAndRelease() {
        List<String> events = new ArrayList<>();
        FakeLock lock = new FakeLock("k1", events);
        DistributedLock distributedLock = new CuratorLockExecutor(path -> lock)
                .execute(bundle(new LockItem("k1", "d1")));

        distributedLock.lock();
        assertThat(distributedLock.isHeldByCurrentThread()).isTrue();
        distributedLock.unlock();

        assertThat(events).containsExactly("acquire:k1", "release:k1");
        assertThat(distributedLock.isHeldByCurrentThread()).isFalse();
    }

    @Test
    @DisplayName("联锁按声明顺序获取并逆序释放")
    void acquiresInOrderAndReleasesInReverse() {
        List<String> events = new ArrayList<>();
        Map<String, FakeLock> locks = Map.of(
                "k1", new FakeLock("k1", events),
                "k2", new FakeLock("k2", events));
        DistributedLock distributedLock = new CuratorLockExecutor(locks::get)
                .execute(bundle(new LockItem("k1", "d1"), new LockItem("k2", "d2")));

        distributedLock.lock();
        assertThat(distributedLock.isHeldByCurrentThread()).isTrue();
        distributedLock.unlock();

        assertThat(events).containsExactly("acquire:k1", "acquire:k2", "release:k2", "release:k1");
    }

    @Test
    @DisplayName("联锁获取超时时回滚已获取的锁并抛超时异常")
    void rollsBackAcquiredLocksAndThrowsOnTimeout() {
        List<String> events = new ArrayList<>();
        Map<String, FakeLock> locks = Map.of(
                "k1", new FakeLock("k1", events),
                "k2", new FakeLock("k2", events, true, false));
        DistributedLock distributedLock = new CuratorLockExecutor(locks::get)
                .execute(bundle(new LockItem("k1", "d1"), new LockItem("k2", "d2")));

        assertThatThrownBy(distributedLock::lock)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        assertThat(events).containsExactly("acquire:k1", "acquire:k2", "release:k1");
    }

    @Test
    @DisplayName("获取被中断时恢复中断标志并抛异常")
    void restoresInterruptFlagAndThrowsOnInterruptedAcquire() {
        FakeLock lock = new FakeLock("k1", new ArrayList<>(), false, true);
        DistributedLock distributedLock = new CuratorLockExecutor(path -> lock)
                .execute(bundle(new LockItem("k1", "d1")));

        assertThatThrownBy(distributedLock::lock)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Lock acquire interrupted");
        assertThat(Thread.interrupted()).isTrue();
    }

    @Test
    @DisplayName("未加锁直接释放时抛非法监视器状态异常")
    void throwsIllegalMonitorStateWhenUnlockingUnheldLock() {
        DistributedLock distributedLock = new CuratorLockExecutor(path -> new FakeLock("k1", new ArrayList<>()))
                .execute(bundle(new LockItem("k1", "d1")));

        assertThatThrownBy(distributedLock::unlock)
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    private static LockBundle bundle(LockItem... items) {
        return new LockBundle(List.of(items), new LockProperties(3000, 30000), "plan");
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> null));
    }

    private static final class FakeLock implements InterProcessLock {

        private final String name;
        private final List<String> events;
        private final boolean failAcquire;
        private final boolean interruptAcquire;
        private boolean acquired;

        private FakeLock(String name, List<String> events) {
            this(name, events, false, false);
        }

        private FakeLock(String name, List<String> events, boolean failAcquire, boolean interruptAcquire) {
            this.name = name;
            this.events = events;
            this.failAcquire = failAcquire;
            this.interruptAcquire = interruptAcquire;
        }

        @Override
        public void acquire() throws Exception {
            acquire(-1, null);
        }

        @Override
        public boolean acquire(long time, TimeUnit unit) throws Exception {
            events.add("acquire:" + name);
            if (interruptAcquire) {
                throw new InterruptedException();
            }
            acquired = !failAcquire;
            return acquired;
        }

        @Override
        public void release() {
            events.add("release:" + name);
            acquired = false;
        }

        @Override
        public boolean isAcquiredInThisProcess() {
            return acquired;
        }
    }
}
