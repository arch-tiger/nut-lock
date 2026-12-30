package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockTemplate 串接获取与执行两层、编排加锁与释放的测试。
 *
 * @author LiXin
 * @since 2026/12/29
 */
class NutLockTemplateTest {

    private static final LockProperties PROPERTIES = LockProperties.builder().timeout(2_000L).expire(0).build();
    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();

    private final CapturingInMemoryLockExecutor executor = new CapturingInMemoryLockExecutor();

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderLock.class, OrderLock::new);
        LockDefinition.register(StockLock.class, StockLock::new);
    }

    @Test
    void run执行业务逻辑并返回结果() {
        String result = NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).run(() -> "done:o1");
        assertThat(result).isEqualTo("done:o1");
    }

    @Test
    void runWithoutResult执行业务逻辑() {
        AtomicBoolean executed = new AtomicBoolean();
        NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> executed.set(true));
        assertThat(executed).isTrue();
    }

    @Test
    void 执行结束后释放锁() throws Exception {
        NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                });
        assertThat(tryAcquireAsync(executor, "o1").get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 多个define按声明顺序组装单锁信息() {
        NutLockTemplate.with(FORMATTER, executor)
                .define(new OrderLock(), "o1")
                .define(new StockLock(), "s1")
                .properties(PROPERTIES)
                .runWithoutResult(() -> {
                });
        assertThat(executor.infos.get(0).stream().map(LockInfo::key).toList()).containsExactly(
                FORMATTER.format(LockIdentity.builder().namespace("order").parts(List.of("o1")).build()),
                FORMATTER.format(LockIdentity.builder().namespace("stock").parts(List.of("s1")).build()));
    }

    @Test
    void properties透传到单锁信息() {
        NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                });
        LockInfo info = executor.infos.get(0).get(0);
        assertThat(info.properties().timeout()).isEqualTo(PROPERTIES.timeout());
        assertThat(info.properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 业务逻辑抛异常时向外传播() {
        assertThatThrownBy(() -> NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).run(() -> {
                    throw new IllegalArgumentException("business failed");
                }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("business failed");
    }

    @Test
    void 业务逻辑抛异常时仍释放锁() throws Exception {
        assertThatThrownBy(() -> NutLockTemplate.with(FORMATTER, executor).define(new OrderLock(), "o1")
                .properties(PROPERTIES).runWithoutResult(() -> {
                    throw new IllegalArgumentException("business failed");
                }))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(tryAcquireAsync(executor, "o1").get(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 加锁超时时业务逻辑不执行() throws Exception {
        InMemoryLockExecutor holder = new InMemoryLockExecutor();
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Boolean> holding = CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = holder.execute(List.of(lockInfo("o1", 1_000L, 0)));
            lock.lock();
            try {
                held.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Wait interrupted", e);
                }
                return true;
            } finally {
                lock.unlock();
            }
        });
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();
        AtomicBoolean executed = new AtomicBoolean();
        assertThatThrownBy(() -> NutLockTemplate.with(FORMATTER, holder).define(new OrderLock(), "o1")
                .properties(LockProperties.builder().timeout(30).expire(0).build())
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

    private static LockInfo lockInfo(String key, long timeout, long expire) {
        LockIdentity identity = LockIdentity.builder().namespace("order").parts(List.of(key)).build();
        // 模拟上层 Calculator 下发终态值：缺省时长回退全局默认，执行端只接收正数终态。
        long finalTimeout = timeout > 0 ? timeout : LockConstant.DEFAULT_TIMEOUT;
        long finalExpire = expire > 0 ? expire : LockConstant.DEFAULT_EXPIRE;
        return LockInfo.builder()
                .key(FORMATTER.format(identity))
                .properties(LockProperties.builder().timeout(finalTimeout).expire(finalExpire).build())
                .description("订单 [namespace=order, parts=[" + key + "]]")
                .build();
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(InMemoryLockExecutor executor, String key) {
        return CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = executor.execute(List.of(lockInfo(key, 0, 0)));
            lock.lock();
            try {
                return true;
            } finally {
                lock.unlock();
            }
        });
    }

    private static final class CapturingInMemoryLockExecutor extends InMemoryLockExecutor {
        private final List<List<LockInfo>> infos = new ArrayList<>();

        @Override
        public DistributedLock execute(List<LockInfo> infos) {
            this.infos.add(infos);
            return super.execute(infos);
        }
    }

    private static final class OrderLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    private static final class StockLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("stock")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }
}
