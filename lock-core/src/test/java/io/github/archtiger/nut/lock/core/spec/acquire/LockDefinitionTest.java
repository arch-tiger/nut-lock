package io.github.archtiger.nut.lock.core.spec.acquire;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 锁定义注册与缓存读取测试：按原始类型注册、泛型解析校验、重复注册快速失败与未注册行为。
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

    static final class DuplicateLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return specOf("duplicate", "test-duplicate");
        }
    }

    static final class DuplicateFactoryLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return specOf("duplicate-factory", "test-duplicate-factory");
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
    @DisplayName("按原始类型注册后取回实例")
    void retrievesInstanceByDeclaredRawType() {
        LockDefinition.register(DirectLock.class, DirectLock::new);
        LockDefinitionEntry entry = LockDefinition.getOrThrow(DirectLock.class);
        assertThat(entry.instance()).isInstanceOf(DirectLock.class);
    }

    @Test
    @DisplayName("缓存条目保留声明类型的泛型实参")
    void preservesDeclaredGenericArgumentInCacheEntry() {
        LockDefinition.register(GenericLock.class, GenericLock::new);
        LockDefinitionEntry entry = LockDefinition.getOrThrow(GenericLock.class);
        assertThat(entry.parameterType()).isEqualTo(Integer.class);
    }

    @Test
    @DisplayName("未注册时get返回null")
    void returnsNullForUnregisteredDefinition() {
        assertThat(LockDefinition.get(UnregisteredLock.class)).isNull();
    }

    @Test
    @DisplayName("未注册时getOrThrow抛未注册异常")
    void throwsWhenGettingUnregisteredDefinition() {
        assertThatThrownBy(() -> LockDefinition.getOrThrow(UnregisteredLock.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LockDefinition is not registered");
    }

    @Test
    @DisplayName("同类型重复注册抛异常并报出两处调用点")
    void reportsBothOriginsOnDuplicateRegistration() {
        LockDefinition.register(DuplicateLock.class, DuplicateLock::new);

        assertThatThrownBy(() -> LockDefinition.register(DuplicateLock.class, DuplicateLock::new))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LockDefinition is already registered: " + DuplicateLock.class.getName())
                .hasMessageContaining("first registered at " + LockDefinitionTest.class.getName())
                .hasMessageContaining("duplicate at " + LockDefinitionTest.class.getName());
    }

    @Test
    @DisplayName("同类型重复注册不调用工厂")
    void doesNotInvokeFactoryOnDuplicateRegistration() {
        AtomicInteger calls = new AtomicInteger();
        LockDefinition.register(DuplicateFactoryLock.class, () -> {
            calls.incrementAndGet();
            return new DuplicateFactoryLock();
        });

        assertThatThrownBy(() -> LockDefinition.register(DuplicateFactoryLock.class, DuplicateFactoryLock::new))
                .isInstanceOf(IllegalStateException.class);
        assertThat(calls).hasValue(1);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    @DisplayName("声明类型泛型不可解析时拒绝注册")
    void rejectsUnresolvableDeclaredGenericType() {
        assertThatThrownBy(() -> LockDefinition.register(RawLock.class, RawLock::new))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot resolve LockDefinition parameter type");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    @DisplayName("泛型解析失败时不写入缓存")
    void doesNotCacheWhenGenericResolutionFails() {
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
