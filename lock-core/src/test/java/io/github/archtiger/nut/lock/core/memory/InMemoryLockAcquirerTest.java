package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer.Lease;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockSpec;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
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
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 0));
        try {
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), 30, 0));
            assertThatThrownBy(() -> other.get(2, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        } finally {
            lock.unlock();
        }
    }

    @Test
    void 释放后其他线程可获取() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 0));
        try {
            assertThat(lock.isHeldByCurrentThread()).isTrue();
        } finally {
            lock.unlock();
        }
        CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                request(List.of(ORDER), 200, 0));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 租期到期后其他线程可抢占() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 80));
        try {
            Thread.sleep(150);
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), 200, 0));
            assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            lock.unlock();
        }
    }

    @Test
    void 原持有者过期后释放不误删新持有者锁() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock first = acquirer.acquire(request(List.of(ORDER), 200, 60));
        CountDownLatch secondAcquired = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 500, 0));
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
        CompletableFuture<Boolean> third = tryAcquireAsync(acquirer,
                request(List.of(ORDER), 30, 0));
        assertThatThrownBy(() -> third.get(2, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        releaseSecond.countDown();
        assertThat(second.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 已获取句柄不支持lock() {
        DistributedLock lock = new InMemoryLockAcquirer().acquire(request(List.of(ORDER), 200, 0));
        assertThatThrownBy(lock::lock)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("DistributedLock does not support lock acquisition");
    }

    @Test
    void 已获取句柄不支持lockInterruptibly() {
        DistributedLock lock = new InMemoryLockAcquirer().acquire(request(List.of(ORDER), 200, 0));
        assertThatThrownBy(lock::lockInterruptibly)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("DistributedLock does not support lock acquisition");
    }

    @Test
    void 已获取句柄不支持tryLock() {
        DistributedLock lock = new InMemoryLockAcquirer().acquire(request(List.of(ORDER), 200, 0));
        assertThatThrownBy(lock::tryLock)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("DistributedLock does not support lock acquisition");
    }

    @Test
    void 已获取句柄不支持带超时的tryLock() {
        DistributedLock lock = new InMemoryLockAcquirer().acquire(request(List.of(ORDER), 200, 0));
        assertThatThrownBy(() -> lock.tryLock(10, TimeUnit.MILLISECONDS))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("DistributedLock does not support lock acquisition");
    }

    @Test
    void 已获取句柄不支持newCondition() {
        DistributedLock lock = new InMemoryLockAcquirer().acquire(request(List.of(ORDER), 200, 0));
        assertThatThrownBy(lock::newCondition)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("DistributedLock does not support newCondition");
    }

    @Test
    void 联锁按声明顺序获取并输出明文() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(
                request(List.of(ORDER, STOCK), 200, 0));
        try {
            assertThat(lock.identity()).containsSubsequence("order:o1", "stock:s1");
        } finally {
            lock.unlock();
        }
    }

    @Test
    void 联锁获取失败时逆序回滚已获取的锁() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        CountDownLatch secondHeld = new CountDownLatch(1);
        CompletableFuture<Boolean> holder = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = acquirer.acquire(request(List.of(STOCK), 500, 0));
            try {
                secondHeld.countDown();
                sleep(200);
                return true;
            } finally {
                lock.unlock();
            }
        });
        assertThat(secondHeld.await(1, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> acquirer.acquire(request(List.of(ORDER, STOCK), 30, 0)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        DistributedLock free = acquirer.acquire(request(List.of(ORDER), 30, 0));
        try {
            assertThat(free.isHeldByCurrentThread()).isTrue();
        } finally {
            free.unlock();
        }
        assertThat(holder.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 非持有线程释放锁时报错() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 0));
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
    void 明文与压缩key同时出现在诊断描述中() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        assertThat(acquirer.describe(request(List.of(ORDER), 200, 0)))
                .matches("order:o1 \\(order:[0-9a-f]{32}\\)");
    }

    @Test
    void 租期到期后释放仍可正常unlock() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        assertThatCode(lock::unlock).doesNotThrowAnyException();
    }

    @Test
    void 超时时间为0时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockAcquirer(), 0);
    }

    @Test
    void 超时时间为负数时使用默认超时() throws Exception {
        assertDefaultTimeoutUsed(new InMemoryLockAcquirer(), -1);
    }

    @Test
    void 过期时间为0时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockAcquirer(), 0);
    }

    @Test
    void 过期时间为负数时使用默认过期() throws Exception {
        assertDefaultExpireUsed(new InMemoryLockAcquirer(), -1);
    }

    @Test
    void 释放后租期条目被清除() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        acquirer.acquire(request(List.of(ORDER), 200, 0)).unlock();
        assertThat(acquirer.activeLeaseCount()).isZero();
    }

    @Test
    void 租期到期后过期条目被清理() throws Exception {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        acquirer.acquire(request(List.of(ORDER), 200, 60));
        Thread.sleep(120);
        DistributedLock lock = acquirer.acquire(request(List.of(STOCK), 200, 0));
        try {
            assertThat(acquirer.activeLeaseCount()).isEqualTo(1);
        } finally {
            lock.unlock();
        }
    }

    @Test
    void 联锁部分租期未持有时释放报错() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        DistributedLock lock = new InMemoryDistributedLock(acquirer, List.of(held, unheld), "test");

        assertThatThrownBy(lock::unlock)
                .isInstanceOf(IllegalMonitorStateException.class)
                .hasMessageContaining("Lock is not held by current thread");
    }

    @Test
    void 联锁部分释放仍释放其余租期() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        Lease held = new Lease("held", new ReentrantLock(), Long.MAX_VALUE, 1);
        Lease unheld = new Lease("unheld", new ReentrantLock(), Long.MAX_VALUE, 2);
        held.lock().lock();
        DistributedLock lock = new InMemoryDistributedLock(acquirer, List.of(held, unheld), "test");

        assertThatThrownBy(lock::unlock).isInstanceOf(IllegalMonitorStateException.class);
        assertThat(held.lock().isLocked()).isFalse();
    }

    @Test
    void 空identities在获取锁前报错() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        assertThatThrownBy(() -> acquirer.acquire(new LockRequest(List.of(), new LockProperties(0, 0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("LockRequest requires at least one identity");
    }

    @Test
    void nullIdentities在获取锁前报错() {
        InMemoryLockAcquirer acquirer = new InMemoryLockAcquirer();
        assertThatThrownBy(() -> acquirer.acquire(new LockRequest(null, new LockProperties(0, 0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("LockRequest requires at least one identity");
    }

    @Test
    void nullProperties构造请求时报错() {
        assertThatThrownBy(() -> new LockRequest(List.of(ORDER), null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("properties must not be null");
    }

    @Test
    void identities含null元素时报错() {
        assertThatThrownBy(() -> new LockRequest(Arrays.asList(ORDER, null), new LockProperties(0, 0)))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("identities must not contain null");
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
                .calculator(p -> List.of(p)))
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

    private static void assertDefaultTimeoutUsed(InMemoryLockAcquirer acquirer, long timeout) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, 0));
            try {
                held.countDown();
                sleep(80);
            } finally {
                lock.unlock();
            }
        });
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Boolean> other = tryAcquireAsync(acquirer, request(List.of(ORDER), timeout, 0));
        assertThat(other.get(2, TimeUnit.SECONDS)).isTrue();
        holder.get(2, TimeUnit.SECONDS);
    }

    private static void assertDefaultExpireUsed(InMemoryLockAcquirer acquirer, long expire) throws Exception {
        DistributedLock lock = acquirer.acquire(request(List.of(ORDER), 200, expire));
        try {
            CompletableFuture<Boolean> other = tryAcquireAsync(acquirer,
                    request(List.of(ORDER), 30, 0));
            assertThatThrownBy(() -> other.get(1, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Lock acquire timed out");
        } finally {
            lock.unlock();
        }
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockAcquirer acquirer, LockRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = acquirer.acquire(request);
            try {
                return true;
            } finally {
                lock.unlock();
            }
        });
    }

    private static LockRequest request(List<LockIdentity> identities, long timeout, long expire) {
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
