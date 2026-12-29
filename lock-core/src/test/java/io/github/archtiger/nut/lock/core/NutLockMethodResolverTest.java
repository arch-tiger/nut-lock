package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.KeyCalculator;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.LockSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockMethodResolver 的方法注解解析与异常校验测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class NutLockMethodResolverTest {

    private static final LockProperties DEFAULTS = new LockProperties(Duration.ofSeconds(3), null);

    private final List<LockRequest> requests = new ArrayList<>();

    private final LockAcquirer acquirer = new LockAcquirer() {
        @Override
        public DistributedLock acquire(LockRequest request) {
            requests.add(request);
            return new DistributedLock() {
                @Override
                public void lock() {
                }

                @Override
                public void lockInterruptibly() {
                }

                @Override
                public boolean tryLock() {
                    return true;
                }

                @Override
                public boolean tryLock(long time, TimeUnit unit) {
                    return true;
                }

                @Override
                public void unlock() {
                }

                @Override
                public String identity() {
                    return describe(request);
                }

                @Override
                public boolean isHeldByCurrentThread() {
                    return true;
                }
            };
        }

        @Override
        public String toPlainText(LockIdentity identity) {
            return identity.namespace() + ":" + String.join(":", identity.parts());
        }

        @Override
        public String toCompressedKey(LockIdentity identity) {
            return identity.namespace() + ":" + String.join("-", identity.parts());
        }
    };

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderIdLock.class, OrderIdLock::new);
        LockDefinition.register(SkuIdLock.class, SkuIdLock::new);
    }

    @Test
    void 单锁解析产出对应锁身份() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).identities()).containsExactly(new LockIdentity("order", List.of("o1")));
    }

    @Test
    void 联锁按声明顺序收集锁身份() throws NoSuchMethodException {
        Method method = method("multi", String.class, String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1", "s1"})
                .run(() -> "o1:s1");
        assertThat(requests.get(0).identities()).containsExactly(
                new LockIdentity("order", List.of("o1")),
                new LockIdentity("sku", List.of("s1")));
    }

    @Test
    void 注解时长覆盖全局默认值() throws NoSuchMethodException {
        Method method = method("customProperties", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).properties())
                .isEqualTo(new LockProperties(Duration.ofMillis(500), Duration.ofMillis(1000)));
    }

    @Test
    void 缺省时长取全局默认时长() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).properties())
                .isEqualTo(new LockProperties(DEFAULTS.timeout(), Duration.ofMillis(LockConstant.DEFAULT_EXPIRE)));
    }

    @Test
    void 返回构建器支持无返回值执行() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).runWithoutResult(() -> {
        });
        assertThat(requests).hasSize(1);
    }

    @Test
    void 锁定义未注册时报错() throws NoSuchMethodException {
        Method method = method("unregistered", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not registered");
    }

    @Test
    void 方法未标注NutLock时报错() throws NoSuchMethodException {
        Method method = method("plain", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("@NutLock is missing");
    }

    @Test
    void 锁项数组为空时报错() throws NoSuchMethodException {
        Method method = method("emptyItems", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least one");
    }

    @Test
    void paramName不存在时报错() throws NoSuchMethodException {
        Method method = method("missingParam", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot find parameter 'missing'");
    }

    @Test
    void args长度与方法形参数不一致时报错() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1", "o2"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("args length must match");
    }

    @Test
    void 锁参数为null时报错() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{null}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lock param must not be null");
    }

    @Test
    void 索引定位解析对应实参() throws NoSuchMethodException {
        Method method = method("indexed", String.class, String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1", "s1"})
                .run(() -> "o1");
        assertThat(requests.get(0).identities()).containsExactly(new LockIdentity("order", List.of("o1")));
    }

    @Test
    void 联锁全部使用索引定位() throws NoSuchMethodException {
        Method method = method("multiIndexed", String.class, String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1", "s1"})
                .run(() -> "o1:s1");
        assertThat(requests.get(0).identities()).containsExactly(
                new LockIdentity("order", List.of("o1")),
                new LockIdentity("sku", List.of("s1")));
    }

    @Test
    void 混写索引与形参名时报错() throws NoSuchMethodException {
        Method method = method("mixed", String.class, String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1", "s1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("style must be consistent");
    }

    @Test
    void paramName格式非法时报错() throws NoSuchMethodException {
        Method method = method("illegalFormat", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("numeric index or a valid Java identifier");
    }

    @Test
    void timeout为负数时使用全局默认超时() throws NoSuchMethodException {
        Method method = method("negativeTimeout", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).properties().timeout()).isEqualTo(DEFAULTS.timeout());
    }

    @Test
    void expire为负数时使用全局默认过期() throws NoSuchMethodException {
        Method method = method("negativeExpire", String.class);
        NutLockMethodResolver.resolve(acquirer, DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).properties().expire())
                .isEqualTo(Duration.ofMillis(LockConstant.DEFAULT_EXPIRE));
    }

    @Test
    void 默认超时为null时使用默认超时() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(acquirer, new LockProperties(null, null), method, new Object[]{"o1"})
                .run(() -> "o1");
        assertThat(requests.get(0).properties().timeout())
                .isEqualTo(Duration.ofMillis(LockConstant.DEFAULT_TIMEOUT));
    }

    private static Method method(String name, Class<?>... paramTypes) throws NoSuchMethodException {
        return Target.class.getDeclaredMethod(name, paramTypes);
    }

    private static final class OrderIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    private static final class SkuIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("sku")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    private static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("未注册").namespace("unregistered")
                    .calculator(p -> KeyCalculator.keys(p));
        }
    }

    private static final class Target {

        @NutLock({@NutLock.Item(definition = OrderIdLock.class, paramName = "orderId")})
        String single(String orderId) {
            return orderId;
        }

        @NutLock({
                @NutLock.Item(definition = OrderIdLock.class, paramName = "orderId"),
                @NutLock.Item(definition = SkuIdLock.class, paramName = "skuId")
        })
        String multi(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock(value = {@NutLock.Item(definition = OrderIdLock.class, paramName = "orderId")},
                timeout = 500, expire = 1000)
        String customProperties(String orderId) {
            return orderId;
        }

        @NutLock({@NutLock.Item(definition = OrderIdLock.class, paramName = "missing")})
        String missingParam(String orderId) {
            return orderId;
        }

        @NutLock({@NutLock.Item(definition = UnregisteredLock.class, paramName = "orderId")})
        String unregistered(String orderId) {
            return orderId;
        }

        @NutLock({})
        String emptyItems(String orderId) {
            return orderId;
        }

        @NutLock(value = {@NutLock.Item(definition = OrderIdLock.class, paramName = "orderId")}, timeout = -1)
        String negativeTimeout(String orderId) {
            return orderId;
        }

        @NutLock(value = {@NutLock.Item(definition = OrderIdLock.class, paramName = "orderId")}, expire = -1)
        String negativeExpire(String orderId) {
            return orderId;
        }

        String plain(String orderId) {
            return orderId;
        }

        @NutLock({@NutLock.Item(definition = OrderIdLock.class, paramName = "0")})
        String indexed(String orderId, String skuId) {
            return orderId;
        }

        @NutLock({
                @NutLock.Item(definition = OrderIdLock.class, paramName = "0"),
                @NutLock.Item(definition = SkuIdLock.class, paramName = "1")
        })
        String multiIndexed(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock({
                @NutLock.Item(definition = OrderIdLock.class, paramName = "0"),
                @NutLock.Item(definition = SkuIdLock.class, paramName = "skuId")
        })
        String mixed(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock({@NutLock.Item(definition = OrderIdLock.class, paramName = "#abc")})
        String illegalFormat(String orderId) {
            return orderId;
        }
    }
}
