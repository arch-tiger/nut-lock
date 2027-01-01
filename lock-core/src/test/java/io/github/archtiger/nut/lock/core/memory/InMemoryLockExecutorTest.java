package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor.Lease;
import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 内存锁执行层与分布式锁的互斥、租期、延迟加锁与联锁回滚测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class InMemoryLockExecutorTest {

    private static final LockIdentity ORDER = LockIdentity.builder().namespace("order").parts(List.of("o1")).build();
    private static final LockIdentity STOCK = LockIdentity.builder().namespace("stock").parts(List.of("s1")).build();
    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();

    @Test
    @DisplayName("持有期间其他线程获取超时报错")
    void timesOutOtherThreadWhileLockIsHeld() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 200, 0));
        try {
            CompletableFuture<Boolean> other = tryAcquireAsync(executor, bundle(List.of(ORDER), 30, 0));
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        } finally {
            lock.unlock();
        }
    }

    @Test
    @DisplayName("释放后其他线程可获取")
    void allowsOtherThreadToAcquireAfterRelease() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 200, 0));
        try {
            assertThat(lock.isHeldByCurrentThread()).isTrue();
        } finally {
            lock.unlock();
        }
        CompletableFuture<Boolean> other = tryAcquireAsync(executor, bundle(List.of(ORDER), 200, 0));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("租期到期后其他线程可抢占")
    void allowsOtherThreadToAcquireAfterLeaseExpiry() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 200, 80));
        try {
            Thread.sleep(150);
            CompletableFuture<Boolean> other = tryAcquireAsync(executor, bundle(List.of(ORDER), 200, 0));
            assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            lock.unlock();
        }
    }

    @Test
    @DisplayName("原持有者过期后释放不误删新持有者锁")
    void doesNotDeleteNewOwnerLockAfterOldLeaseExpires() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock first = executeAndLock(executor, bundle(List.of(ORDER), 200, 60));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 500, 0));
            try {
                secondAcquired.countDown();
                try {
                    releaseSecond.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            } finally {
                lock.unlock();
            }
        });
        Thread.sleep(120);
        assertThat(secondAcquired.await(1, TimeUnit.SECONDS)).isTrue();
        first.unlock();
        CompletableFuture<Boolean> third = tryAcquireAsync(executor, bundle(List.of(ORDER), 30, 0));
        assertThatThrownBy(() -> third.get(2, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("execute后未调用lock不获取锁")
    void doesNotAcquireLockBeforeLockIsCalled() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock deferred = executor.execute(bundle(List.of(ORDER), 30, 0));
        assertThat(deferred.isHeldByCurrentThread()).isFalse();
        assertThat(tryAcquireAsync(executor, bundle(List.of(ORDER), 200, 0)).get(2, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(deferred::unlock)
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    @Test
    @DisplayName("未加锁直接释放报错")
    void rejectsUnlockWithoutLock() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executor.execute(bundle(List.of(ORDER), 200, 0));
        assertThatThrownBy(lock::unlock)
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    @Test
    @DisplayName("联锁按声明顺序获取并输出明文")
    void acquiresMultiLockInOrderAndLogsPlainParts() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockBundle bundle = bundle(List.of(ORDER, STOCK), 200, 0);
        DistributedLock lock = executeAndLock(executor, bundle);
        try {
            assertThat(lock.description())
                    .containsSubsequence("namespace=order, parts=[o1]", "namespace=stock, parts=[s1]");
        } finally {
            lock.unlock();
        }
    }

    @Test
    @DisplayName("联锁获取失败时逆序回滚已获取的锁")
    void rollsBackAcquiredLocksInReverseOnFailure() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        CountDownLatch secondHeld = new CountDownLatch(1);
        CompletableFuture<Boolean> holder = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle(List.of(STOCK), 500, 0));
            try {
                secondHeld.countDown();
                sleep(200);
                return true;
            } finally {
                lock.unlock();
            }
        });
        assertThat(secondHeld.await(1, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> executeAndLock(executor, bundle(List.of(ORDER, STOCK), 30, 0)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        DistributedLock free = executeAndLock(executor, bundle(List.of(ORDER), 30, 0));
        try {
            assertThat(free.isHeldByCurrentThread()).isTrue();
        } finally {
            free.unlock();
        }
        assertThat(holder.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("非持有线程释放锁时报错")
    void rejectsUnlockFromNonOwnerThread() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 200, 0));
        try {
            CompletableFuture<Void> other = CompletableFuture.runAsync(lock::unlock);
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalMonitorStateException.class);
        } finally {
            lock.unlock();
        }
    }

    @Test
    @DisplayName("明文与压缩key同时出现在诊断描述中")
    void includesPlainPartsAndCompressedKeyInDescription() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        assertThat(bundle(List.of(ORDER), 200, 0).planText())
                .matches("namespace=order, parts=\\[o1\\] \\(nut_lock:order:[0-9a-f]{32}\\)");
    }

    @Test
    @DisplayName("租期到期后释放仍可正常释放")
    void releasesSuccessfullyAfterLeaseExpiry() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        assertThatCode(lock::unlock).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("释放后租期条目被清除")
    void removesLeaseAfterRelease() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        executeAndLock(executor, bundle(List.of(ORDER), 200, 0)).unlock();
        assertThat(executor.activeLeaseCount()).isZero();
    }

    @Test
    @DisplayName("租期到期后过期条目被清理")
    void removesExpiredLeaseAfterExpiry() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        executeAndLock(executor, bundle(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        DistributedLock lock = executeAndLock(executor, bundle(List.of(STOCK), 200, 0));
        try {
            assertThat(executor.activeLeaseCount()).isEqualTo(1);
        } finally {
            lock.unlock();
        }
    }

    @Test
    @DisplayName("联锁部分租期未持有时释放报错")
    void throwsWhenPartOfMultiLockLeaseIsMissing() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        DistributedLock lock = new InMemoryDistributedLock(executor, () -> List.of(held, unheld), "test");
        lock.lock();

        assertThatThrownBy(lock::unlock)
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    @Test
    @DisplayName("联锁部分释放仍释放其余租期")
    void releasesRemainingLeasesWhenOneIsMissing() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        DistributedLock lock = new InMemoryDistributedLock(executor, () -> List.of(held, unheld), "test");
        lock.lock();

        assertThatThrownBy(lock::unlock).isInstanceOf(IllegalMonitorStateException.class);
        assertThat(held.lock().isLocked()).isFalse();
    }

    @Test
    @DisplayName("空锁项在构造锁计算产物时报错")
    void rejectsEmptyItemsWhenCreatingBundle() {
        assertThatThrownBy(() -> LockBundle.builder()
                .items(List.of())
                .properties(LockProperties.builder().timeout(200).expire(0).build())
                .planText("test")
                .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("items must not be empty");
    }

    @Test
    @DisplayName("null锁计算产物在加锁前报错")
    void rejectsNullBundleBeforeAcquiring() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        assertThatThrownBy(() -> executor.execute(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("LockExecutor requires a lock bundle");
    }

    @Test
    @DisplayName("空白namespace构造身份时报错")
    void rejectsBlankNamespaceWhenCreatingIdentity() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("  ").parts(List.of("o1")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not be blank");
    }

    @Test
    @DisplayName("nullParts构造身份时报错")
    void rejectsNullPartsWhenCreatingIdentity() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("order").parts(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessage("parts must not be null");
    }

    @Test
    @DisplayName("空Parts构造身份时报错")
    void rejectsEmptyPartsWhenCreatingIdentity() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("order").parts(List.of()).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts must not be empty");
    }

    @Test
    @DisplayName("空片段构造身份时报错")
    void rejectsEmptyPartWhenCreatingIdentity() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("order").parts(List.of("")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts[0] must not be null or empty");
    }

    @Test
    @DisplayName("namespace含斜杠构造身份时报错")
    void rejectsSlashInNamespaceWhenCreatingIdentity() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("order/a").parts(List.of("o1")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not contain '/'");
    }

    @Test
    @DisplayName("片段含分隔符构造身份时报错")
    void rejectsDelimiterInIdentityPart() {
        assertThatThrownBy(() -> LockIdentity.builder().namespace("order").parts(List.of("a" + LockConstant.KEY_PART_SEPARATOR + "b")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts[0] must not contain separator");
    }

    @Test
    @DisplayName("含冒号的不同片段划分产生不同key")
    void producesDifferentKeysForDifferentColonSplits() {
        assertThat(LockIdentity.builder().namespace("order").parts(List.of("a:b", "c")).build().compressedParts())
                .isNotEqualTo(LockIdentity.builder().namespace("order").parts(List.of("a", "b:c")).build().compressedParts());
    }

    @Test
    @DisplayName("namespace含斜杠构造规格时报错")
    void rejectsSlashInNamespaceWhenCreatingSpec() {
        assertThatThrownBy(() -> LockSpec.<String>builder()
                .description("desc")
                .namespace("order/a")
                .partsCalculator(p -> List.of(p))
                .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not contain '/'");
    }

    @Test
    @DisplayName("负nanoTime基准下有限租期正常到期")
    void expiresFiniteLeaseWithNegativeNanoTimeBase() {
        assertThat(InMemoryLockExecutor.deadline(-1000, 30_000_000_000L))
                .isEqualTo(-1000L + 30_000_000_000L);
    }

    @Test
    @DisplayName("负nanoTime基准下永久租期不过期")
    void keepsPermanentLeaseWithNegativeNanoTimeBase() {
        assertThat(InMemoryLockExecutor.deadline(-1000, Long.MAX_VALUE)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    @DisplayName("到期时间加法上溢时封顶为不过期")
    void capsExpirationOnOverflowAsNeverExpiring() {
        assertThat(InMemoryLockExecutor.deadline(Long.MAX_VALUE - 10, 20)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    @DisplayName("等待者获取后租期从本次获取时刻起算")
    void startsLeaseFromSuccessfulWaiterAcquire() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock first = executeAndLock(executor, bundle(List.of(ORDER), 500, 400));
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 500, 400));
            try {
                sleep(280);
                return lock.isHeldByCurrentThread();
            } finally {
                lock.unlock();
            }
        });
        sleep(150);
        first.unlock();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("等待者刷新租期期间其他线程无法抢占")
    void blocksOtherThreadsDuringWaiterLeaseRefresh() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock first = executeAndLock(executor, bundle(List.of(ORDER), 500, 400));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 500, 400));
            try {
                secondAcquired.countDown();
                try {
                    releaseSecond.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            } finally {
                lock.unlock();
            }
        });
        sleep(150);
        first.unlock();
        assertThat(secondAcquired.await(1, TimeUnit.SECONDS)).isTrue();
        sleep(280);
        CompletableFuture<Boolean> third = tryAcquireAsync(executor, bundle(List.of(ORDER), 30, 0));
        assertThatThrownBy(() -> third.get(2, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("释放时存在等待者不删除当前租期条目")
    void keepsLeaseOnReleaseWhenWaiterExists() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        DistributedLock first = executeAndLock(executor, bundle(List.of(ORDER), 500, 0));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle(List.of(ORDER), 500, 0));
            try {
                secondAcquired.countDown();
                try {
                    releaseSecond.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            } finally {
                lock.unlock();
            }
        });
        sleep(50);
        first.unlock();
        assertThat(secondAcquired.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(executor.activeLeaseCount()).isEqualTo(1);
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    private static DistributedLock executeAndLock(InMemoryLockExecutor executor, LockBundle bundle) {
        DistributedLock lock = executor.execute(bundle);
        lock.lock();
        return lock;
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockExecutor executor, LockBundle bundle) {
        return CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executeAndLock(executor, bundle);
            try {
                return true;
            } finally {
                lock.unlock();
            }
        });
    }

    private static LockItem item(LockIdentity identity) {
        String key = FORMATTER.format(identity);
        return new LockItem(key,
                "namespace=" + identity.namespace() + ", parts=" + identity.parts() + " (" + key + ")");
    }

    private static LockBundle bundle(List<LockIdentity> identities, long timeout, long expire) {
        // 模拟上层 Calculator 下发终态值：缺省时长回退全局默认，执行端只接收正数终态。
        long finalTimeout = timeout > 0 ? timeout : LockConstant.DEFAULT_TIMEOUT;
        long finalExpire = expire > 0 ? expire : LockConstant.DEFAULT_EXPIRE;
        List<LockItem> items = identities.stream().map(InMemoryLockExecutorTest::item).toList();
        String planText = items.stream().map(LockItem::planText).collect(Collectors.joining(","));
        return LockBundle.builder()
                .items(items)
                .properties(LockProperties.builder().timeout(finalTimeout).expire(finalExpire).build())
                .planText(planText)
                .build();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Sleep interrupted", e);
        }
    }
}
