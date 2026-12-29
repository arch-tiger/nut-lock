package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.LockItem;
import io.github.archtiger.nut.lock.core.NutLock;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockAcquirer;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.KeyCalculator;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.LockSpec;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockAspect 的 @NutLock AOP 拦截与切面顺序测试。
 *
 * @author LiXin
 * @since 2026/12/29
 */
class NutLockAspectTest {

    private static final LockIdentity ORDER = new LockIdentity("order", List.of("o1"));

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AopAutoConfiguration.class, NutLockAutoConfiguration.class))
            .withUserConfiguration(TestConfig.class);

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderLock.class, OrderLock::new);
        LockDefinition.register(StockLock.class, StockLock::new);
    }

    @Test
    void 单锁方法被自动拦截并组装锁请求() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThat(service.single("o1")).isEqualTo("o1");
            assertThat(context.getBean(CapturingAcquirer.class).requests)
                    .singleElement()
                    .satisfies(request -> assertThat(request.identities()).containsExactly(ORDER));
        });
    }

    @Test
    void 联锁按声明顺序拦截() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            service.multi("o1", "s1");
            assertThat(context.getBean(CapturingAcquirer.class).requests.get(0).identities()).containsExactly(
                    ORDER, new LockIdentity("stock", List.of("s1")));
        });
    }

    @Test
    void 切面使用全局默认时长() {
        contextRunner.withPropertyValues("plant-zen.nut.lock.timeout=1000", "plant-zen.nut.lock.expire=5000")
                .run(context -> {
                    context.getBean(TargetService.class).single("o1");
                    assertThat(context.getBean(CapturingAcquirer.class).requests.get(0).properties())
                            .isEqualTo(new LockProperties(1000, 5000));
                });
    }

    @Test
    void 注解时长覆盖全局默认时长() {
        contextRunner.withPropertyValues("plant-zen.nut.lock.timeout=1000", "plant-zen.nut.lock.expire=5000")
                .run(context -> {
                    context.getBean(TargetService.class).customProperties("o1");
                    assertThat(context.getBean(CapturingAcquirer.class).requests.get(0).properties())
                            .isEqualTo(new LockProperties(200, 600));
                });
    }

    @Test
    void 业务受检异常原样传播并释放锁() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThatThrownBy(() -> service.throwsChecked("o1"))
                    .isInstanceOf(IOException.class)
                    .hasMessage("boom");
            assertThat(tryAcquireAsync(context.getBean(LockAcquirer.class), ORDER).get(2, TimeUnit.SECONDS)).isTrue();
        });
    }

    @Test
    void 锁定义未注册时业务方法不执行() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThatThrownBy(() -> service.withUnregistered("o1"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LockDefinition is not registered");
            assertThat(service.executed).isFalse();
        });
    }

    @Test
    void 切面优先于事务通知执行() {
        contextRunner.run(context -> {
            context.getBean(TargetService.class).withTx("o1");
            assertThat(TransactionAspect.lockHeldDuringTransaction).isTrue();
        });
    }

    @Test
    void JDK接口代理下实现类方法注解生效() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(Api.class, ApiImpl::new)
                .run(context -> {
                    assertThat(context.getBean(Api.class).execute("o1")).isEqualTo("o1");
                    assertThat(context.getBean(CapturingAcquirer.class).requests).singleElement()
                            .satisfies(request -> assertThat(request.identities()).containsExactly(ORDER));
                });
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(LockAcquirer acquirer, LockIdentity identity) {
        return CompletableFuture.supplyAsync(() -> {
            DistributedLock lock = acquirer.acquire(new LockRequest(List.of(identity), new LockProperties(1, 0)));
            try {
                return true;
            } finally {
                lock.unlock();
            }
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        @Primary
        CapturingAcquirer capturingAcquirer() {
            return new CapturingAcquirer();
        }

        @Bean
        TargetService targetService() {
            return new TargetService();
        }

        @Bean
        TransactionAspect transactionAspect(LockAcquirer acquirer) {
            return new TransactionAspect(acquirer);
        }
    }

    static final class CapturingAcquirer extends InMemoryLockAcquirer {
        private final List<LockRequest> requests = new ArrayList<>();

        @Override
        public DistributedLock acquire(LockRequest request) {
            requests.add(request);
            return super.acquire(request);
        }
    }

    @Aspect
    @Order(Ordered.LOWEST_PRECEDENCE)
    static class TransactionAspect {
        static volatile boolean lockHeldDuringTransaction;

        private final LockAcquirer acquirer;

        TransactionAspect(LockAcquirer acquirer) {
            this.acquirer = acquirer;
        }

        @Around("execution(* io.github.archtiger.nut.lock.starter.NutLockAspectTest.TargetService.withTx(..))")
        public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
            try {
                lockHeldDuringTransaction = !tryAcquireAsync(acquirer, ORDER).get(2, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                lockHeldDuringTransaction = true;
            }
            return joinPoint.proceed();
        }
    }

    static class TargetService {
        volatile boolean executed;

        @NutLock({@LockItem(definition = OrderLock.class, paramName = "orderId")})
        String single(String orderId) {
            return orderId;
        }

        @NutLock({
                @LockItem(definition = OrderLock.class, paramName = "orderId"),
                @LockItem(definition = StockLock.class, paramName = "skuId")
        })
        String multi(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock(value = {@LockItem(definition = OrderLock.class, paramName = "orderId")},
                timeout = 200, expire = 600)
        String customProperties(String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderLock.class, paramName = "orderId")})
        String throwsChecked(String orderId) throws IOException {
            throw new IOException("boom");
        }

        @NutLock({@LockItem(definition = UnregisteredLock.class, paramName = "orderId")})
        String withUnregistered(String orderId) {
            executed = true;
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderLock.class, paramName = "orderId")})
        String withTx(String orderId) {
            return orderId;
        }
    }

    interface Api {
        String execute(String orderId);
    }

    static class ApiImpl implements Api {
        @Override
        @NutLock({@LockItem(definition = OrderLock.class, paramName = "orderId")})
        public String execute(String orderId) {
            return orderId;
        }
    }

    static final class OrderLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    static final class StockLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("stock")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("未注册").namespace("unregistered")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }
}
