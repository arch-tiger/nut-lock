package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.KeyCalculator;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.LockSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockTemplate 使用内存锁执行加锁、业务与释放的测试。
 *
 * @author LiXin
 * @since 2026/12/29
 */
class NutLockTemplateTest {

    private static final LockProperties PROPERTIES = new LockProperties(Duration.ofSeconds(2), null);

    private final CapturingInMemoryLockAcquirer acquirer = new CapturingInMemoryLockAcquirer();

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderLock.class, OrderLock::new);
        LockDefinition.register(StockLock.class, StockLock::new);
    }

    @Test
    void run执行业务逻辑并返回结果() {
        String result = NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).run(() -> "done:o1");
        assertThat(result).isEqualTo("done:o1");
    }

    @Test
    void runWithoutResult执行业务逻辑() {
        AtomicBoolean executed = new AtomicBoolean();
        NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> executed.set(true));
        assertThat(executed).isTrue();
    }

    @Test
    void 执行结束后释放锁() throws Exception {
        NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                });
        assertThat(tryAcquireAsync(acquirer, "o1").get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 多个define按声明顺序组装联锁请求() {
        NutLockTemplate.with(acquirer)
                .define(new OrderLock(), "o1")
                .define(new StockLock(), "s1")
                .properties(PROPERTIES)
                .runWithoutResult(() -> {
                });
        assertThat(acquirer.requests.get(0).identities()).containsExactly(
                new LockIdentity("order", List.of("o1")),
                new LockIdentity("stock", List.of("s1")));
    }

    @Test
    void properties透传到加锁请求() {
        NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                });
        assertThat(acquirer.requests.get(0).properties()).isEqualTo(PROPERTIES);
    }

    @Test
    void 业务逻辑抛异常时向外传播() {
        assertThatThrownBy(() -> NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).run(() -> {
                    throw new IllegalArgumentException("business failed");
                }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("business failed");
    }

    @Test
    void 业务逻辑抛异常时仍释放锁() throws Exception {
        assertThatThrownBy(() -> NutLockTemplate.with(acquirer).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                    throw new IllegalArgumentException("business failed");
                }))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(tryAcquireAsync(acquirer, "o1").get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 加锁超时时业务逻辑不执行() throws Exception {
        InMemoryLockAcquirer holder = new InMemoryLockAcquirer();
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Boolean> holding = CompletableFuture.supplyAsync(() -> {
            LockRequest request = new LockRequest(
                    List.of(new LockIdentity("order", List.of("o1"))),
                    new LockProperties(Duration.ofSeconds(1), null));
            try (DistributedLock lock = holder.acquire(request)) {
                held.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            }
        });
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();
        AtomicBoolean executed = new AtomicBoolean();
        assertThatThrownBy(() -> NutLockTemplate.with(holder).define(new OrderLock(), "o1")
                .properties(new LockProperties(Duration.ofMillis(30), null))
                .run(() -> {
                    executed.set(true);
                    return "done";
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Lock acquire timed out");
        assertThat(executed).isFalse();
        release.countDown();
        assertThat(holding.get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 缺少锁定义时报错() {
        assertThatThrownBy(() -> NutLockTemplate.with(acquirer).properties(PROPERTIES).run(() -> "done"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("At least one lock definition is required");
    }

    @Test
    void 缺少属性时报错() {
        assertThatThrownBy(() -> NutLockTemplate.with(acquirer).define(new OrderLock(), "o1").run(() -> "done"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("LockProperties is required");
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockAcquirer acquirer, String key) {
        return CompletableFuture.supplyAsync(() -> {
            LockRequest request = new LockRequest(
                    List.of(new LockIdentity("order", List.of(key))),
                    new LockProperties(Duration.ZERO, null));
            try (DistributedLock lock = acquirer.acquire(request)) {
                return true;
            }
        });
    }

    private static final class CapturingInMemoryLockAcquirer extends InMemoryLockAcquirer {
        private final List<LockRequest> requests = new ArrayList<>();

        @Override
        public DistributedLock acquire(LockRequest request) {
            requests.add(request);
            return super.acquire(request);
        }
    }

    private static final class OrderLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    private static final class StockLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("stock")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }
}
