package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * InMemoryLockAcquirer 的进程内互斥、租期与联锁回滚测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class InMemoryLockAcquirerTest {

    private static final LockIdentity ORDER = new LockIdentity("order", List.of("o1"));
    private static final LockIdentity STOCK = new LockIdentity("stock", List.of("s1"));

    @Test
    void 持有期间其他线程获取超时报错() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), null))) {
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), Duration.ofMillis(30), null));
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        }
    }

    @Test
    void 释放后其他线程可获取() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), null))) {
            assertThat(lock.isHeldByCurrentThread()).isTrue();
        }
        CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                request(List.of(ORDER), Duration.ofMillis(200), null));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 租期到期后其他线程可抢占() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), Duration.ofMillis(80)))) {
            Thread.sleep(150);
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), Duration.ofMillis(200), null));
            assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void 原持有者过期后释放不误删新持有者锁() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock first = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), Duration.ofMillis(60)));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(500), null))) {
                secondAcquired.countDown();
                try {
                    releaseSecond.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            }
        });
        Thread.sleep(120);
        assertThat(secondAcquired.await(1, TimeUnit.SECONDS)).isTrue();
        first.close();
        CompletableFuture<Boolean> third = tryAcquireAsync(acquirer,
                request(List.of(ORDER), Duration.ofMillis(30), null));
        assertThatThrownBy(() -> third.get(2, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 同线程可重入但不延长租期() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        LockRequest lease = request(List.of(ORDER), Duration.ofMillis(200), Duration.ofMillis(120));
        DistributedLock lock = acquirer.acquire(lease);
        Thread.sleep(80);
        lock.lock();
        Thread.sleep(80);
        CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                request(List.of(ORDER), Duration.ofMillis(200), null));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        lock.close();
    }

    @Test
    void 联锁按声明顺序获取并输出明文() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        try (DistributedLock lock = acquirer.acquire(
                request(List.of(ORDER, STOCK), Duration.ofMillis(200), null))) {
            assertThat(lock.identity()).containsSubsequence("order:o1", "stock:s1");
        }
    }

    @Test
    void 联锁获取失败时逆序回滚已获取的锁() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        CountDownLatch secondHeld = new CountDownLatch(1);
        CompletableFuture<Boolean> holder = CompletableFuture.supplyAsync(() -> {
            try (DistributedLock lock = acquirer.acquire(request(List.of(STOCK), Duration.ofMillis(500), null))) {
                secondHeld.countDown();
                sleep(200);
                return true;
            }
        });
        assertThat(secondHeld.await(1, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> acquirer.acquire(request(List.of(ORDER, STOCK), Duration.ofMillis(30), null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        try (DistributedLock free = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(30), null))) {
            assertThat(free.isHeldByCurrentThread()).isTrue();
        }
        assertThat(holder.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 非持有线程释放锁时报错() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), null))) {
            CompletableFuture<Void> other = CompletableFuture.runAsync(lock::unlock);
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalMonitorStateException.class);
        }
    }

    @Test
    void 明文与压缩key同时出现在诊断描述中() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        assertThat(acquirer.describe(request(List.of(ORDER), Duration.ofMillis(200), null)))
                .matches("order:o1 \\(order:[0-9a-f]{32}\\)");
    }

    @Test
    void 租期到期后关闭不抛异常() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), Duration.ofMillis(60)));
        Thread.sleep(120);
        assertThatCode(lock::close).doesNotThrowAnyException();
    }

    @Test
    void 超时时间为0时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockAcquirer(), Duration.ZERO);
    }

    @Test
    void 超时时间为负数时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockAcquirer(), Duration.ofMillis(-1));
    }

    @Test
    void 过期时间为0时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockAcquirer(), Duration.ZERO);
    }

    @Test
    void 过期时间为负数时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockAcquirer(), Duration.ofMillis(-1));
    }

    @Test
    void 过期时间为null时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockAcquirer(), null);
    }

    private static void assertDefaultTimeoutUsed(InMemoryLockAcquirer acquirer, Duration timeout) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), null))) {
                held.countDown();
                sleep(80);
            }
        });
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Boolean> other = tryAcquireAsync(acquirer, request(List.of(ORDER), timeout, null));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        holder.get(2, TimeUnit.SECONDS);
    }

    private static void assertDefaultExpireUsed(InMemoryLockAcquirer acquirer, Duration expire) throws Exception {
        try (DistributedLock lock = acquirer.acquire(request(List.of(ORDER), Duration.ofMillis(200), expire))) {
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), Duration.ofMillis(30), null));
            assertThatThrownBy(() -> other.get(1, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        }
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockAcquirer acquirer, LockRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try (DistributedLock lock = acquirer.acquire(request)) {
                return true;
            }
        });
    }

    private static LockRequest request(List<LockIdentity> identities, Duration timeout, Duration expire) {
        return new LockRequest(identities, new LockProperties(timeout, expire));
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
