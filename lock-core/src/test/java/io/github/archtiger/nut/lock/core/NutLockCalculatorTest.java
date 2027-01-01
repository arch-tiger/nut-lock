package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 锁计算器测试：验证单锁与联锁计算、缺省时长回退、正数透传与 key/描述组装。
 *
 * @author LiXin
 * @since 2026/12/30
 */
class NutLockCalculatorTest {

    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderLock.class, OrderLock::new);
        LockDefinition.register(StockLock.class, StockLock::new);
    }

    @Test
    @DisplayName("超时时间为0时回退默认超时")
    void fallsBackToDefaultTimeoutWhenZero() {
        LockBundle bundle = calculate(0, 30_000L);
        assertThat(bundle.properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
    }

    @Test
    @DisplayName("超时时间为负数时回退默认超时")
    void fallsBackToDefaultTimeoutWhenNegative() {
        LockBundle bundle = calculate(-1, 30_000L);
        assertThat(bundle.properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
    }

    @Test
    @DisplayName("超时时间为正数时原样透传")
    void passesThroughPositiveTimeout() {
        LockBundle bundle = calculate(2_000L, 30_000L);
        assertThat(bundle.properties().timeout()).isEqualTo(2_000L);
    }

    @Test
    @DisplayName("过期时间为0时回退默认过期")
    void fallsBackToDefaultExpireWhenZero() {
        LockBundle bundle = calculate(3_000L, 0);
        assertThat(bundle.properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    @DisplayName("过期时间为负数时回退默认过期")
    void fallsBackToDefaultExpireWhenNegative() {
        LockBundle bundle = calculate(3_000L, -1);
        assertThat(bundle.properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    @DisplayName("过期时间为正数时原样透传")
    void passesThroughPositiveExpire() {
        LockBundle bundle = calculate(3_000L, 60_000L);
        assertThat(bundle.properties().expire()).isEqualTo(60_000L);
    }

    @Test
    @DisplayName("计算产物包含格式化key")
    void bundleContainsFormattedKey() {
        LockBundle bundle = calculate(2_000L, 30_000L);
        assertThat(bundle.items().get(0).key()).startsWith("nut_lock:order:")
                .isNotEqualTo("nut_lock:order:");
    }

    @Test
    @DisplayName("描述包含规格命名空间与片段")
    void descriptionIncludesSpecNamespaceAndParts() {
        LockBundle bundle = calculate(2_000L, 30_000L);
        assertThat(bundle.planText())
                .contains("测试锁")
                .contains("namespace=order")
                .contains("parts=[o1]")
                .contains(bundle.items().get(0).key());
    }

    @Test
    @DisplayName("单锁产物不是联锁")
    void singleItemBundleIsNotMultiLock() {
        assertThat(calculate(2_000L, 30_000L).isMultiLock()).isFalse();
    }

    @Test
    @DisplayName("联锁按声明顺序产出锁项")
    void producesMultiLockItemsInDeclarationOrder() {
        LockBundle bundle = NutLockCalculator.begin().formatter(FORMATTER)
                .define(binding(OrderLock.class, "o1"))
                .define(binding(StockLock.class, "s1"))
                .properties(LockProperties.builder().timeout(2_000L).expire(30_000L).build())
                .calculate();
        assertThat(bundle.items().stream().map(LockItem::key).toList()).containsExactly(
                FORMATTER.format(identity("order", "o1")),
                FORMATTER.format(identity("stock", "s1")));
    }

    @Test
    @DisplayName("联锁产物是联锁")
    void multiItemBundleIsMultiLock() {
        LockBundle bundle = NutLockCalculator.begin().formatter(FORMATTER)
                .define(binding(OrderLock.class, "o1"))
                .define(binding(StockLock.class, "s1"))
                .properties(LockProperties.builder().timeout(2_000L).expire(30_000L).build())
                .calculate();
        assertThat(bundle.isMultiLock()).isTrue();
    }

    @Test
    @DisplayName("联锁描述按声明顺序拼接各项描述")
    void concatenatesDescriptionsInDeclarationOrder() {
        LockBundle bundle = NutLockCalculator.begin().formatter(FORMATTER)
                .define(binding(OrderLock.class, "o1"))
                .define(binding(StockLock.class, "s1"))
                .properties(LockProperties.builder().timeout(2_000L).expire(30_000L).build())
                .calculate();
        assertThat(bundle.planText())
                .containsSubsequence(bundle.items().get(0).planText(), bundle.items().get(1).planText());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    @DisplayName("计算期按缓存泛型校验实参类型")
    void validatesArgumentTypeAgainstCachedGenericsDuringCalculation() {
        NutLockCalculator.PropertiesStep step = ((NutLockCalculator.DefineStep) NutLockCalculator.begin().formatter(FORMATTER))
                .define(new LockDefinitionBinding((Class) OrderLock.class, 1));
        assertThatThrownBy(() -> step.properties(LockProperties.builder().timeout(2_000L).expire(30_000L).build()).calculate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lock param type mismatch: expected java.lang.String but got java.lang.Integer");
    }

    private static <T> LockDefinitionBinding<T> binding(Class<? extends LockDefinition<T>> definitionType, T param) {
        return new LockDefinitionBinding<>(definitionType, param);
    }

    private static LockIdentity identity(String namespace, String part) {
        return LockIdentity.builder().namespace(namespace).parts(List.of(part)).build();
    }

    private static LockBundle calculate(long timeout, long expire) {
        return NutLockCalculator.begin().formatter(FORMATTER)
                .define(binding(OrderLock.class, "o1"))
                .properties(LockProperties.builder().timeout(timeout).expire(expire).build())
                .calculate();
    }

    static final class OrderLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("测试锁").namespace("order")
                    .partsCalculator(s -> List.of(s)).build();
        }
    }

    static final class StockLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存锁").namespace("stock")
                    .partsCalculator(s -> List.of(s)).build();
        }
    }
}
