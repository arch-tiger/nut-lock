package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.annotation.Item;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockMethodResolver 的方法注解解析与异常校验测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class NutLockMethodResolverTest {

    private static final LockProperties DEFAULTS = LockProperties.builder().timeout(3_000L).expire(0).build();

    private final List<LockBundle> requests = new ArrayList<>();

    private final LockKeyFormatter formatter = identity ->
            identity.namespace() + ":" + String.join("-", identity.parts());

    private final LockExecutor executor = bundle -> {
        requests.add(bundle);
        return new DistributedLock() {
            @Override
            public void lock() {
            }

            @Override
            public void unlock() {
            }

            @Override
            public boolean isHeldByCurrentThread() {
                return true;
            }

            @Override
            public String description() {
                return bundle.planText();
            }
        };
    };

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderIdLock.class, OrderIdLock::new);
        LockDefinition.register(SkuIdLock.class, SkuIdLock::new);
        LockDefinition.register(BridgedLock.class, BridgedLock::new);
        LockDefinition.register(ObjectLock.class, ObjectLock::new);
    }

    @Test
    @DisplayName("单锁解析产出对应锁身份")
    void resolvesSingleLockIntoIdentity() throws NoSuchMethodException {
        Method method = method("single", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).items().stream().map(LockItem::key).toList()).containsExactly("order:o1");
    }

    @Test
    @DisplayName("联锁按声明顺序收集锁身份")
    void collectsMultiLockIdentitiesInDeclarationOrder() throws NoSuchMethodException {
        Method method = method("multi", String.class, String.class);
        run(DEFAULTS, method, new Object[]{"o1", "s1"}, () -> "o1:s1");
        assertThat(requests.get(0).items().stream().map(LockItem::key).toList()).containsExactly(
                "order:o1", "sku:s1");
    }

    @Test
    @DisplayName("注解时长覆盖全局默认值")
    void annotationPropertiesOverrideGlobalDefaults() throws NoSuchMethodException {
        Method method = method("customProperties", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).properties().timeout()).isEqualTo(500);
        assertThat(requests.get(0).properties().expire()).isEqualTo(1000);
    }

    @Test
    @DisplayName("缺省时长取全局默认时长")
    void fallsBackToGlobalDefaultProperties() throws NoSuchMethodException {
        Method method = method("single", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).properties().timeout()).isEqualTo(DEFAULTS.timeout());
        assertThat(requests.get(0).properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    @DisplayName("锁方案支持无返回值执行")
    void supportsRunnableExecution() throws NoSuchMethodException {
        Method method = method("single", String.class);
        runWithoutResult(DEFAULTS, method, new Object[]{"o1"});
        assertThat(requests).hasSize(1);
    }

    @Test
    @DisplayName("锁定义未注册时报错")
    void rejectsUnregisteredLockDefinition() throws NoSuchMethodException {
        Method method = method("unregistered", String.class);
        assertThatThrownBy(() -> runWithoutResult(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not registered");
    }

    @Test
    @DisplayName("方法未标注NutLock时报错")
    void rejectsMethodWithoutNutLockAnnotation() throws NoSuchMethodException {
        Method method = method("plain", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("@NutLock is missing");
    }

    @Test
    @DisplayName("锁项数组为空时报错")
    void rejectsEmptyLockItems() throws NoSuchMethodException {
        Method method = method("emptyItems", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least one");
    }

    @Test
    @DisplayName("paramName不存在时报错")
    void rejectsMissingParamName() throws NoSuchMethodException {
        Method method = method("missingParam", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot find parameter 'missing'");
    }

    @Test
    @DisplayName("args长度与方法形参数不一致时报错")
    void rejectsMismatchedArgsLength() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1", "o2"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("args length must match");
    }

    @Test
    @DisplayName("锁参数为null时报错")
    void rejectsNullLockArgument() throws NoSuchMethodException {
        Method method = method("single", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{null}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lock param must not be null");
    }

    @Test
    @DisplayName("timeout为负数时使用全局默认超时")
    void fallsBackToDefaultTimeoutWhenTimeoutIsNegative() throws NoSuchMethodException {
        Method method = method("negativeTimeout", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).properties().timeout()).isEqualTo(DEFAULTS.timeout());
    }

    @Test
    @DisplayName("expire为负数时使用全局默认过期")
    void fallsBackToDefaultExpireWhenExpireIsNegative() throws NoSuchMethodException {
        Method method = method("negativeExpire", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).properties().expire())
                .isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    @DisplayName("默认属性为非正数时使用默认时长")
    void usesDefaultPropertiesWhenConfiguredDefaultsAreNonPositive() throws NoSuchMethodException {
        Method method = method("single", String.class);
        run(LockProperties.builder().timeout(0).expire(-1).build(), method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
        assertThat(requests.get(0).properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    @DisplayName("索引形式paramName取对应实参")
    void resolvesArgumentByIndexExpression() throws NoSuchMethodException {
        Method method = method("byIndex", String.class, String.class);
        run(DEFAULTS, method, new Object[]{"cmd", "o1"}, () -> "o1");
        assertThat(requests.get(0).items().stream().map(LockItem::key).toList()).containsExactly("order:o1");
    }

    @Test
    @DisplayName("索引越界时报错")
    void rejectsOutOfBoundsIndex() throws NoSuchMethodException {
        Method method = method("indexOutOfBounds", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of bounds");
    }

    @Test
    @DisplayName("paramName格式非法时报错")
    void rejectsInvalidParamNameFormat() throws NoSuchMethodException {
        Method method = method("badFormat", String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Java identifier");
    }

    @Test
    @DisplayName("定位模式混用时抛错")
    void rejectsMixedResolutionModes() throws NoSuchMethodException {
        Method method = method("mixedMode", String.class, String.class);
        assertThatThrownBy(() -> NutLockMethodResolver.resolve(DEFAULTS, method, new Object[]{"o1", "s1"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mixed");
    }

    @Test
    @DisplayName("锁参数类型与定义T不匹配时报错")
    void rejectsMismatchedLockArgumentType() throws NoSuchMethodException {
        Method method = method("wrongParamType", Integer.class);
        assertThatThrownBy(() -> runWithoutResult(DEFAULTS, method, new Object[]{1}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lock param type mismatch: expected java.lang.String but got java.lang.Integer");
    }

    @Test
    @DisplayName("继承泛型基类的锁定义解析T")
    void resolvesGenericArgumentFromBaseClass() throws NoSuchMethodException {
        Method method = method("bridged", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).items().stream().map(LockItem::key).toList()).containsExactly("bridged:o1");
    }

    @Test
    @DisplayName("锁定义T为Object时按Object校验")
    void validatesAgainstObjectWhenDefinitionTypeIsObject() throws NoSuchMethodException {
        Method method = method("objectTyped", String.class);
        run(DEFAULTS, method, new Object[]{"o1"}, () -> "o1");
        assertThat(requests.get(0).items().stream().map(LockItem::key).toList()).containsExactly("object:o1");
    }

    private <T> T run(LockProperties defaults, Method method, Object[] args, Supplier<T> action) {
        LockRequest request = NutLockMethodResolver.resolve(defaults, method, args);
        NutLockTemplate.DefineStep defineStep = NutLockTemplate.begin().formatter(formatter).executor(executor);
        NutLockTemplate.PropertiesStep propertiesStep = null;
        for (LockDefinitionBinding<?> binding : request.bindings()) {
            propertiesStep = defineStep.define(binding);
            defineStep = propertiesStep;
        }
        return propertiesStep.properties(request.properties()).run(action);
    }

    private void runWithoutResult(LockProperties defaults, Method method, Object[] args) {
        run(defaults, method, args, () -> null);
    }

    private static Method method(String name, Class<?>... paramTypes) throws NoSuchMethodException {
        return Target.class.getDeclaredMethod(name, paramTypes);
    }

    private static final class OrderIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    private static final class SkuIdLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("sku")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    private static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("未注册").namespace("unregistered")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    private static class BridgedBaseLock<T> implements LockDefinition<T> {
        @Override
        public LockSpec<T> spec() {
            return LockSpec.<T>builder().description("桥接").namespace("bridged")
                    .partsCalculator(p -> List.of(String.valueOf(p)))
                    .build();
        }
    }

    private static final class BridgedLock extends BridgedBaseLock<String> {
    }

    private static final class ObjectLock implements LockDefinition<Object> {
        @Override
        public LockSpec<Object> spec() {
            return LockSpec.<Object>builder().description("任意").namespace("object")
                    .partsCalculator(p -> List.of(String.valueOf(p)))
                    .build();
        }
    }

    private static final class Target {

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "orderId")})
        String single(String orderId) {
            return orderId;
        }

        @NutLock({
                @Item(definition = OrderIdLock.class, paramName = "orderId"),
                @Item(definition = SkuIdLock.class, paramName = "skuId")
        })
        String multi(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock(value = {@Item(definition = OrderIdLock.class, paramName = "orderId")},
                timeout = 500, expire = 1000)
        String customProperties(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "missing")})
        String missingParam(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = UnregisteredLock.class, paramName = "orderId")})
        String unregistered(String orderId) {
            return orderId;
        }

        @NutLock({})
        String emptyItems(String orderId) {
            return orderId;
        }

        @NutLock(value = {@Item(definition = OrderIdLock.class, paramName = "orderId")}, timeout = -1)
        String negativeTimeout(String orderId) {
            return orderId;
        }

        @NutLock(value = {@Item(definition = OrderIdLock.class, paramName = "orderId")}, expire = -1)
        String negativeExpire(String orderId) {
            return orderId;
        }

        String plain(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "1")})
        String byIndex(String cmd, String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "5")})
        String indexOutOfBounds(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "#abc")})
        String badFormat(String orderId) {
            return orderId;
        }

        @NutLock({
                @Item(definition = OrderIdLock.class, paramName = "0"),
                @Item(definition = SkuIdLock.class, paramName = "skuId")
        })
        String mixedMode(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock({@Item(definition = OrderIdLock.class, paramName = "orderId")})
        String wrongParamType(Integer orderId) {
            return String.valueOf(orderId);
        }

        @NutLock({@Item(definition = BridgedLock.class, paramName = "orderId")})
        String bridged(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = ObjectLock.class, paramName = "orderId")})
        String objectTyped(String orderId) {
            return orderId;
        }
    }
}
