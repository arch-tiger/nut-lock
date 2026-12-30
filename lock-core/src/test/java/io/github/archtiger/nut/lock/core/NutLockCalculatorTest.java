package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单锁计算器测试：验证缺省时长回退、正数透传与锁身份/key/描述组装。
 *
 * @author LiXin
 * @since 2026/12/30
 */
class NutLockCalculatorTest {

    private static final LockDefinition<String> DEFINITION = new LockDefinition<>() {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder()
                    .description("测试锁")
                    .namespace("order")
                    .partsCalculator(s -> List.of(s))
                    .build();
        }
    };

    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();

    @Test
    void 超时时间为0时回退默认超时() {
        LockInfo info = calculate(0, 30_000L);
        assertThat(info.properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
    }

    @Test
    void 超时时间为负数时回退默认超时() {
        LockInfo info = calculate(-1, 30_000L);
        assertThat(info.properties().timeout()).isEqualTo(LockConstant.DEFAULT_TIMEOUT);
    }

    @Test
    void 超时时间为正数时原样透传() {
        LockInfo info = calculate(2_000L, 30_000L);
        assertThat(info.properties().timeout()).isEqualTo(2_000L);
    }

    @Test
    void 过期时间为0时回退默认过期() {
        LockInfo info = calculate(3_000L, 0);
        assertThat(info.properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 过期时间为负数时回退默认过期() {
        LockInfo info = calculate(3_000L, -1);
        assertThat(info.properties().expire()).isEqualTo(LockConstant.DEFAULT_EXPIRE);
    }

    @Test
    void 过期时间为正数时原样透传() {
        LockInfo info = calculate(3_000L, 60_000L);
        assertThat(info.properties().expire()).isEqualTo(60_000L);
    }

    @Test
    void 计算产物包含锁身份与格式化key() {
        LockInfo info = calculate(2_000L, 30_000L);
        assertThat(info.identity().namespace()).isEqualTo("order");
        assertThat(info.identity().parts()).containsExactly("o1");
        assertThat(info.key()).isEqualTo("order:" + info.identity().compressedParts());
    }

    @Test
    void 描述包含规格命名空间与片段() {
        LockInfo info = calculate(2_000L, 30_000L);
        assertThat(info.description())
                .contains("测试锁")
                .contains("namespace=order")
                .contains("parts=[o1]")
                .contains(info.key());
    }

    private static LockInfo calculate(long timeout, long expire) {
        return NutLockCalculator.with(FORMATTER)
                .define(DEFINITION, "o1")
                .properties(LockProperties.builder().timeout(timeout).expire(expire).build())
                .calculate();
    }
}
