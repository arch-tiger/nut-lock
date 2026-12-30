package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor.Lease;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 内存锁执行层与释放层的互斥、租期与联锁回滚测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class InMemoryLockExecutorTest {

    private static final LockIdentity ORDER = new LockIdentity("order", List.of("o1"));
    private static final LockIdentity STOCK = new LockIdentity("stock", List.of("s1"));
    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();
    private static final InMemoryLockReleaser RELEASER = new InMemoryLockReleaser();

    @Test
    void 持有期间其他线程获取超时报错() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 0));
        try {
            CompletableFuture<Boolean> other = tryAcquireAsync(executor, infos(List.of(ORDER), 30, 0));
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        } finally {
            RELEASER.release(lock);
        }
    }

    @Test
    void 释放后其他线程可获取() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 0));
        try {
            assertThat(RELEASER.isHeldByCurrentThread(lock)).isTrue();
        } finally {
            RELEASER.release(lock);
        }
        CompletableFuture<Boolean> other = tryAcquireAsync(executor, infos(List.of(ORDER), 200, 0));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 租期到期后其他线程可抢占() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 80));
        try {
            Thread.sleep(150);
            CompletableFuture<Boolean> other = tryAcquireAsync(executor, infos(List.of(ORDER), 200, 0));
            assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            RELEASER.release(lock);
        }
    }

    @Test
    void 原持有者过期后释放不误删新持有者锁() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle first = executor.execute(infos(List.of(ORDER), 200, 60));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            LockHandle lock = executor.execute(infos(List.of(ORDER), 500, 0));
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
                RELEASER.release(lock);
            }
        });
        Thread.sleep(120);
        assertThat(secondAcquired.await(1, TimeUnit.SECONDS)).isTrue();
        RELEASER.release(first);
        CompletableFuture<Boolean> third = tryAcquireAsync(executor, infos(List.of(ORDER), 30, 0));
        assertThatThrownBy(() -> third.get(2, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 联锁按声明顺序获取并输出明文() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        List<LockInfo> infos = infos(List.of(ORDER, STOCK), 200, 0);
        LockHandle lock = executor.execute(infos);
        try {
            assertThat(lock.identity())
                    .containsSubsequence("namespace=order, parts=[o1]", "namespace=stock, parts=[s1]");
        } finally {
            RELEASER.release(lock);
        }
    }

    @Test
    void 联锁获取失败时逆序回滚已获取的锁() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        CountDownLatch secondHeld = new CountDownLatch(1);
        CompletableFuture<Boolean> holder = CompletableFuture.supplyAsync(() -> {
            LockHandle lock = executor.execute(infos(List.of(STOCK), 500, 0));
            try {
                secondHeld.countDown();
                sleep(200);
                return true;
            } finally {
                RELEASER.release(lock);
            }
        });
        assertThat(secondHeld.await(1, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> executor.execute(infos(List.of(ORDER, STOCK), 30, 0)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        LockHandle free = executor.execute(infos(List.of(ORDER), 30, 0));
        try {
            assertThat(RELEASER.isHeldByCurrentThread(free)).isTrue();
        } finally {
            RELEASER.release(free);
        }
        assertThat(holder.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 非持有线程释放锁时报错() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 0));
        try {
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> RELEASER.release(lock));
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalMonitorStateException.class);
        } finally {
            RELEASER.release(lock);
        }
    }

    @Test
    void 明文与压缩key同时出现在诊断描述中() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        assertThat(executor.describe(infos(List.of(ORDER), 200, 0)))
                .matches("namespace=order, parts=\\[o1\\] \\(order:[0-9a-f]{32}\\)");
    }

    @Test
    void 租期到期后释放仍可正常释放() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        assertThatCode(() -> RELEASER.release(lock)).doesNotThrowAnyException();
    }

    @Test
    void 超时时间为0时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockExecutor(), 0);
    }

    @Test
    void 超时时间为负数时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockExecutor(), -1);
    }

    @Test
    void 过期时间为0时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockExecutor(), 0);
    }

    @Test
    void 过期时间为负数时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockExecutor(), -1);
    }

    @Test
    void 释放后租期条目被清除() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        RELEASER.release(executor.execute(infos(List.of(ORDER), 200, 0)));
        assertThat(executor.activeLeaseCount()).isZero();
    }

    @Test
    void 租期到期后过期条目被清理() throws Exception {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        executor.execute(infos(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        LockHandle lock = executor.execute(infos(List.of(STOCK), 200, 0));
        try {
            assertThat(executor.activeLeaseCount()).isEqualTo(1);
        } finally {
            RELEASER.release(lock);
        }
    }

    @Test
    void 联锁部分租期未持有时释放报错() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        LockInfo heldInfo = info(ORDER, 200, 0);
        LockInfo unheldInfo = info(STOCK, 200, 0);
        LockHandle lock = new InMemoryLockHandle(executor, List.of(held, unheld),
                executor.describe(List.of(heldInfo, unheldInfo)));

        assertThatThrownBy(() -> RELEASER.release(lock))
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    @Test
    void 联锁部分释放仍释放其余租期() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        LockHandle lock = new InMemoryLockHandle(executor, List.of(held, unheld), "test");

        assertThatThrownBy(() -> RELEASER.release(lock)).isInstanceOf(IllegalMonitorStateException.class);
        assertThat(held.lock().isLocked()).isFalse();
    }

    @Test
    void 空单锁信息在加锁前报错() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        assertThatThrownBy(() -> executor.execute(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("LockExecutor requires at least one lock info");
    }

    @Test
    void null单锁信息在加锁前报错() {
        InMemoryLockExecutor executor = new InMemoryLockExecutor();
        assertThatThrownBy(() -> executor.execute(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("LockExecutor requires at least one lock info");
    }

    @Test
    void 空白namespace构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("  ", List.of("o1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not be blank");
    }

    @Test
    void nullParts构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("order", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("parts must not be null");
    }

    @Test
    void 空Parts构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("order", List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts must not be empty");
    }

    @Test
    void 空片段构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("order", List.of("")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts[0] must not be null or empty");
    }

    @Test
    void namespace含斜杠构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("order/a", List.of("o1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not contain '/'");
    }

    @Test
    void namespace含斜杠构造规格时报错() {
        assertThatThrownBy(() -> LockSpec.<String>builder()
                .description("desc")
                .namespace("order/a")
                .partsCalculator(p -> List.of(p)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("namespace must not contain '/'");
    }

    @Test
    void 片段含分隔符构造身份时报错() {
        assertThatThrownBy(() -> new LockIdentity("order", List.of("a" + LockConstant.KEY_PART_SEPARATOR + "b")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("parts[0] must not contain separator");
    }

    @Test
    void 含冒号的不同片段划分产生不同key() {
        assertThat(new LockIdentity("order", List.of("a:b", "c")).compressedParts())
                .isNotEqualTo(new LockIdentity("order", List.of("a", "b:c")).compressedParts());
    }

    private static void assertDefaultTimeoutUsed(InMemoryLockExecutor executor, long timeout) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            LockHandle lock = executor.execute(infos(List.of(ORDER), 200, 0));
            try {
                held.countDown();
                sleep(80);
            } finally {
                RELEASER.release(lock);
            }
        });
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Boolean> other = tryAcquireAsync(executor, infos(List.of(ORDER), timeout, 0));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        holder.get(2, TimeUnit.SECONDS);
    }

    private static void assertDefaultExpireUsed(InMemoryLockExecutor executor, long expire) throws Exception {
        LockHandle lock = executor.execute(infos(List.of(ORDER), 200, expire));
        try {
            CompletableFuture<Boolean> other = tryAcquireAsync(executor, infos(List.of(ORDER), 30, 0));
            assertThatThrownBy(() -> other.get(1, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        } finally {
            RELEASER.release(lock);
        }
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockExecutor executor, List<LockInfo> infos) {
        return CompletableFuture.supplyAsync(() -> {
            LockHandle lock = executor.execute(infos);
            try {
                return true;
            } finally {
                RELEASER.release(lock);
            }
        });
    }

    private static LockInfo info(LockIdentity identity, long timeout, long expire) {
        return new LockInfo(identity, FORMATTER.format(identity), new LockProperties(timeout, expire));
    }

    private static List<LockInfo> infos(List<LockIdentity> identities, long timeout, long expire) {
        return identities.stream().map(identity -> info(identity, timeout, expire)).toList();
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
