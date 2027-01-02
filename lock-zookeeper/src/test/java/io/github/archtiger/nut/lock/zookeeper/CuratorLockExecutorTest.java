package io.github.archtiger.nut.lock.zookeeper;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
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
    @DisplayName("超出容量时淘汰最旧未持有条目")
    void evictsOldestUnheldEntryWhenCapacityExceeded() {
        CuratorMutexRegistry registry = registryWithCapacity(2);
        InterProcessLock first = registry.obtain("/a");
        registry.obtain("/b");
        registry.obtain("/c");

        assertThat(registry.obtain("/a")).isNotSameAs(first);
    }

    @Test
    @DisplayName("命中后移至表尾，超容时先淘汰更旧条目")
    void evictsLeastRecentlyUsedEntryAfterHit() {
        CuratorMutexRegistry registry = registryWithCapacity(2);
        registry.obtain("/a");
        InterProcessLock second = registry.obtain("/b");
        registry.obtain("/a");
        registry.obtain("/c");

        assertThat(registry.obtain("/b")).isNotSameAs(second);
    }

    @Test
    @DisplayName("最旧条目被持有时保留")
    void retainsHeldEntryWhenCapacityExceeded() {
        Map<String, ControllableMutex> mutexes = new HashMap<>();
        CuratorMutexRegistry registry = registryWithCapacity(2, mutexes);
        InterProcessLock held = registry.obtain("/held");
        mutexes.get("/held").setHeld(true);
        registry.obtain("/second");
        registry.obtain("/third");

        assertThat(registry.obtain("/held")).isSameAs(held);
    }

    @Test
    @DisplayName("跳过被持有的最旧条目后淘汰下一条未持有条目")
    void evictsUnheldEntryBehindHeldEntryWhenCapacityExceeded() {
        Map<String, ControllableMutex> mutexes = new HashMap<>();
        CuratorMutexRegistry registry = registryWithCapacity(2, mutexes);
        registry.obtain("/held");
        mutexes.get("/held").setHeld(true);
        InterProcessLock second = registry.obtain("/second");
        registry.obtain("/third");

        assertThat(registry.obtain("/second")).isNotSameAs(second);
    }

    @Test
    @DisplayName("全部条目被持有而超容时保留已取实例")
    void allowsTemporaryOverCapacityWhenAllEntriesHeld() {
        Map<String, ControllableMutex> mutexes = new HashMap<>();
        CuratorMutexRegistry registry = registryWithCapacity(1, mutexes);
        InterProcessLock held = registry.obtain("/held");
        mutexes.get("/held").setHeld(true);
        InterProcessLock other = registry.obtain("/other");

        assertThat(registry.obtain("/other")).isSameAs(other);
        assertThat(registry.obtain("/held")).isSameAs(held);
    }

    @Test
    @DisplayName("持有释放后下一次未命中淘汰回落至容量内")
    void evictsDownToCapacityOnNextMissAfterRelease() {
        Map<String, ControllableMutex> mutexes = new HashMap<>();
        CuratorMutexRegistry registry = registryWithCapacity(1, mutexes);
        registry.obtain("/held");
        mutexes.get("/held").setHeld(true);
        InterProcessLock other = registry.obtain("/other");
        mutexes.get("/held").setHeld(false);
        registry.obtain("/trigger");

        assertThat(registry.obtain("/other")).isNotSameAs(other);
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

    @Test
    @DisplayName("非持有线程判定为未持有")
    void reportsNotHeldForNonOwnerThread() throws Exception {
        DistributedLock distributedLock = new CuratorLockExecutor(path -> new FakeLock("k1", new ArrayList<>()))
                .execute(bundle(new LockItem("k1", "d1")));
        distributedLock.lock();

        boolean[] held = {true};
        Thread other = new Thread(() -> held[0] = distributedLock.isHeldByCurrentThread());
        other.start();
        other.join();

        assertThat(held[0]).isFalse();
    }

    @Test
    @DisplayName("非持有线程释放时抛非法监视器状态异常")
    void throwsIllegalMonitorStateWhenNonOwnerUnlocks() throws Exception {
        List<String> events = new ArrayList<>();
        DistributedLock distributedLock = new CuratorLockExecutor(path -> new FakeLock("k1", events))
                .execute(bundle(new LockItem("k1", "d1")));
        distributedLock.lock();

        Throwable[] thrown = new Throwable[1];
        Thread other = new Thread(() -> {
            try {
                distributedLock.unlock();
            } catch (Throwable t) {
                thrown[0] = t;
            }
        });
        other.start();
        other.join();

        assertThat(thrown[0]).isInstanceOf(IllegalMonitorStateException.class)
                .hasMessage("Lock is not held by current thread: plan");
        assertThat(events).containsExactly("acquire:k1");
    }

    @Test
    @DisplayName("同线程重入加锁只累计计数并在最后一次释放时释放底层锁")
    void countsReentrantLockAndReleasesOnceOnFinalUnlock() {
        List<String> events = new ArrayList<>();
        DistributedLock distributedLock = new CuratorLockExecutor(path -> new FakeLock("k1", events))
                .execute(bundle(new LockItem("k1", "d1")));
        distributedLock.lock();
        distributedLock.lock();

        distributedLock.unlock();
        assertThat(distributedLock.isHeldByCurrentThread()).isTrue();
        assertThat(events).containsExactly("acquire:k1");

        distributedLock.unlock();
        assertThat(distributedLock.isHeldByCurrentThread()).isFalse();
        assertThat(events).containsExactly("acquire:k1", "release:k1");
    }

    @Test
    @DisplayName("释放失败时保留持有状态且可重试成功")
    void retainsHeldStateWhenReleaseFails() {
        List<String> events = new ArrayList<>();
        FakeLock lock = new FakeLock("k1", events);
        lock.failNextRelease();
        DistributedLock distributedLock = new CuratorLockExecutor(path -> lock)
                .execute(bundle(new LockItem("k1", "d1")));
        distributedLock.lock();

        assertThatThrownBy(distributedLock::unlock)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Lock release failed: plan");
        assertThat(distributedLock.isHeldByCurrentThread()).isTrue();

        distributedLock.unlock();
        assertThat(distributedLock.isHeldByCurrentThread()).isFalse();
        assertThat(events).containsExactly("acquire:k1", "release:k1", "release:k1");
    }

    private static LockBundle bundle(LockItem... items) {
        return new LockBundle(List.of(items), new LockProperties(3000, 30000), "plan");
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> null));
    }

    private static CuratorMutexRegistry registryWithCapacity(int capacity) {
        return registryWithCapacity(capacity, new HashMap<>());
    }

    private static CuratorMutexRegistry registryWithCapacity(int capacity, Map<String, ControllableMutex> mutexes) {
        CuratorFramework client = stub(CuratorFramework.class);
        return new CuratorMutexRegistry(capacity, path -> {
            ControllableMutex mutex = new ControllableMutex(client, path);
            mutexes.put(path, mutex);
            return mutex;
        });
    }

    private static class ControllableMutex extends InterProcessMutex {

        private boolean held;

        private ControllableMutex(CuratorFramework client, String path) {
            super(client, path);
        }

        private void setHeld(boolean held) {
            this.held = held;
        }

        @Override
        public boolean isAcquiredInThisProcess() {
            return held;
        }
    }

    private static final class FakeLock implements InterProcessLock {

        private final String name;
        private final List<String> events;
        private final boolean failAcquire;
        private final boolean interruptAcquire;
        private boolean acquired;
        private boolean failReleaseOnce;

        private FakeLock(String name, List<String> events) {
            this(name, events, false, false);
        }

        private FakeLock(String name, List<String> events, boolean failAcquire, boolean interruptAcquire) {
            this.name = name;
            this.events = events;
            this.failAcquire = failAcquire;
            this.interruptAcquire = interruptAcquire;
        }

        private void failNextRelease() {
            this.failReleaseOnce = true;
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
        public void release() throws Exception {
            events.add("release:" + name);
            if (failReleaseOnce) {
                failReleaseOnce = false;
                throw new Exception("release failed");
            }
            acquired = false;
        }

        @Override
        public boolean isAcquiredInThisProcess() {
            return acquired;
        }
    }
}
