package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.annotation.LockItem;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockMethodResolver 的方法注解解析与异常校验测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class NutLockMethodResolverTest {

    private static final LockProperties DEFAULTS = new LockProperties(3_000L, 0);

    private final List<List<LockInfo>> requests = new ArrayList<>();

    private final LockKeyFormatter formatter = identity ->
            identity.namespace() + ":" + String.join("-", identity.parts());

    private final LockExecutor executor = infos -> {
        requests.add(infos);
        return new LockHandle() {
            @Override
            public String identity() {
                return infos.get(0).key();
            }
        };
    };

    private final LockReleaser releaser = new LockReleaser() {
        @Override
        public void release(LockHandle handle) {
        }

        @Override
        public boolean isHeldByCurrentThread(LockHandle handle) {
            return true;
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
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).stream().map(LockInfo::identity).toList()).containsExactly(new LockIdentity("order", List.of("o1")));
    }

    @Test
    void 联锁按声明顺序收集锁身份() throws NoSuchMethodException {
        Method method = method("multi", String.class, String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1", "s1"})
                .run(() -> "o1:s1");
        assertThat(requests.get(0).stream().map(LockInfo::identity).toList()).containsExactly(
                new LockIdentity("order", List.of("o1")),
                new LockIdentity("sku", List.of("s1")));
    }

    @Test
    void 注解时长覆盖全局默认值() throws NoSuchMethodException {
        Method method = method("customProperties", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).get(0).properties().timeout()).isEqualTo(500);
        assertThat(requests.get(0).get(0).properties().expire()).isEqualTo(1000);
    }

    @Test
    void 缺省时长取全局默认时长() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).get(0).properties().timeout()).isEqualTo(DEFAULTS.timeout());
        assertThat(requests.get(0).get(0).properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 返回构建器支持无返回值执行() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).runWithoutResult(() -> {
        });
        assertThat(requests).hasSize(1);
    }

    @Test
    void 锁定义未注册时报错() throws NoSuchMethodException {
        Method method = method("unregistered", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not registered");
    }

    @Test
    void 方法未标注NutLock时报错() throws NoSuchMethodException {
        Method method = method("plain", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("@NutLock is missing");
    }

    @Test
    void 锁项数组为空时报错() throws NoSuchMethodException {
        Method method = method("emptyItems", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least one");
    }

    @Test
    void paramName不存在时报错() throws NoSuchMethodException {
        Method method = method("missingParam", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot find parameter 'missing'");
    }

    @Test
    void args长度与方法形参数不一致时报错() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1", "o2"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("args length must match");
    }

    @Test
    void 锁参数为null时报错() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{null}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lock param must not be null");
    }

    @Test
    void timeout为负数时使用全局默认超时() throws NoSuchMethodException {
        Method method = method("negativeTimeout", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).get(0).properties().timeout()).isEqualTo(DEFAULTS.timeout());
    }

    @Test
    void expire为负数时使用全局默认过期() throws NoSuchMethodException {
        Method method = method("negativeExpire", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}).run(() -> "o1");
        assertThat(requests.get(0).get(0).properties().expire())
                .isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 默认属性为非正数时使用默认时长() throws NoSuchMethodException {
        Method method = method("single", String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,new LockProperties(0, -1), method, new Object[]{"o1"})
                .run(() -> "o1");
        assertThat(requests.get(0).get(0).properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
        assertThat(requests.get(0).get(0).properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 索引形式paramName取对应实参() throws NoSuchMethodException {
        Method method = method("byIndex", String.class, String.class);
        NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"cmd", "o1"}).run(() -> "o1");
        assertThat(requests.get(0).stream().map(LockInfo::identity).toList()).containsExactly(new LockIdentity("order", List.of("o1")));
    }

    @Test
    void 索引越界时报错() throws NoSuchMethodException {
        Method method = method("indexOutOfBounds", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of bounds");
    }

    @Test
    void paramName格式非法时报错() throws NoSuchMethodException {
        Method method = method("badFormat", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Java identifier");
    }

    @Test
    void 定位模式混用时抛错() throws NoSuchMethodException {
        Method method = method("mixedMode", String.class, String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(formatter, executor, releaser,DEFAULTS, method, new Object[]{"o1", "s1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mixed");
    }

    private static Method method(String name, Class<?>... paramTypes) throws NoSuchMethodException {
        return Target.class.getDeclaredMethod(name, paramTypes);
    }

    private static final class OrderIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .partsCalculator(p -> List.of(p));
        }
    }

    private static final class SkuIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("sku")
                    .partsCalculator(p -> List.of(p));
        }
    }

    private static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("未注册").namespace("unregistered")
                    .partsCalculator(p -> List.of(p));
        }
    }

    private static final class Target {

        @NutLock({@LockItem(definition = OrderIdLock.class, paramName = "orderId")})
        String single(String orderId) {
            return orderId;
        }

        @NutLock({
                @LockItem(definition = OrderIdLock.class, paramName = "orderId"),
                @LockItem(definition = SkuIdLock.class, paramName = "skuId")
        })
        String multi(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock(value = {@LockItem(definition = OrderIdLock.class, paramName = "orderId")},
                timeout = 500, expire = 1000)
        String customProperties(String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderIdLock.class, paramName = "missing")})
        String missingParam(String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = UnregisteredLock.class, paramName = "orderId")})
        String unregistered(String orderId) {
            return orderId;
        }

        @NutLock({})
        String emptyItems(String orderId) {
            return orderId;
        }

        @NutLock(value = {@LockItem(definition = OrderIdLock.class, paramName = "orderId")}, timeout = -1)
        String negativeTimeout(String orderId) {
            return orderId;
        }

        @NutLock(value = {@LockItem(definition = OrderIdLock.class, paramName = "orderId")}, expire = -1)
        String negativeExpire(String orderId) {
            return orderId;
        }

        String plain(String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderIdLock.class, paramName = "1")})
        String byIndex(String cmd, String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderIdLock.class, paramName = "5")})
        String indexOutOfBounds(String orderId) {
            return orderId;
        }

        @NutLock({@LockItem(definition = OrderIdLock.class, paramName = "#abc")})
        String badFormat(String orderId) {
            return orderId;
        }

        @NutLock({
                @LockItem(definition = OrderIdLock.class, paramName = "0"),
                @LockItem(definition = SkuIdLock.class, paramName = "skuId")
        })
        String mixedMode(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }
    }
}
