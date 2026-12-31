package io.github.archtiger.nut.lock.core.spec.acquire;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 锁定义注册与缓存读取测试：按原始类型注册、泛型解析校验、已注册不覆盖与未注册行为。
 *
 * @author LiXin
 * @since 2026/12/31
 */
class LockDefinitionTest {

    static final class DirectLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return specOf("direct", "test-direct");
        }
    }

    static final class GenericLock implements LockDefinition<Integer> {
        @Override
        public LockSpec<Integer> spec() {
            return LockSpec.<Integer>builder()
                    .description("generic")
                    .namespace("test-generic")
                    .partsCalculator(p -> List.of(String.valueOf(p)))
                    .build();
        }
    }

    static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return specOf("unregistered", "test-unregistered");
        }
    }

    static final class IdempotentLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return specOf("idempotent", "test-idempotent");
        }
    }

    @SuppressWarnings("rawtypes")
    static final class RawLock implements LockDefinition {
        @Override
        public LockSpec<Object> spec() {
            return rawSpecOf("raw", "test-raw");
        }
    }

    @SuppressWarnings("rawtypes")
    static final class RejectedRawLock implements LockDefinition {
        @Override
        public LockSpec<Object> spec() {
            return rawSpecOf("rejected-raw", "test-rejected-raw");
        }
    }

    @Test
    void 按原始类型注册后取回实例() {
        LockDefinitionEntry entry = LockDefinition.register(DirectLock.class, DirectLock::new);
        assertThat(entry.instance()).isInstanceOf(DirectLock.class);
    }

    @Test
    void 缓存条目保留声明类型的泛型实参() {
        LockDefinitionEntry entry = LockDefinition.register(GenericLock.class, GenericLock::new);
        assertThat(entry.parameterType()).isEqualTo(Integer.class);
    }

    @Test
    void 未注册时get返回null() {
        assertThat(LockDefinition.get(UnregisteredLock.class)).isNull();
    }

    @Test
    void 未注册时getOrThrow抛未注册异常() {
        assertThatThrownBy(() -> LockDefinition.getOrThrow(UnregisteredLock.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LockDefinition is not registered");
    }

    @Test
    void 已注册类型不重复调用工厂() {
        AtomicInteger calls = new AtomicInteger();
        LockDefinition.register(IdempotentLock.class, () -> {
            calls.incrementAndGet();
            return new IdempotentLock();
        });
        LockDefinition.register(IdempotentLock.class, IdempotentLock::new);
        assertThat(calls).hasValue(1);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void 声明类型泛型不可解析时拒绝注册() {
        assertThatThrownBy(() -> LockDefinition.register(RawLock.class, RawLock::new))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot resolve LockDefinition parameter type");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void 泛型解析失败时不写入缓存() {
        assertThatThrownBy(() -> LockDefinition.register(RejectedRawLock.class, RejectedRawLock::new))
                .isInstanceOf(IllegalStateException.class);
        assertThat(LockDefinition.get(RejectedRawLock.class)).isNull();
    }

    private static LockSpec<String> specOf(String description, String namespace) {
        return LockSpec.<String>builder()
                .description(description)
                .namespace(namespace)
                .partsCalculator(p -> List.of(p))
                .build();
    }

    private static LockSpec<Object> rawSpecOf(String description, String namespace) {
        return LockSpec.<Object>builder()
                .description(description)
                .namespace(namespace)
                .partsCalculator(p -> List.of(String.valueOf(p)))
                .build();
    }
}
