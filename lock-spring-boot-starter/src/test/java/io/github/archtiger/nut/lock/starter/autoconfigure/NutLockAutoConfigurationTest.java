package io.github.archtiger.nut.lock.starter.autoconfigure;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.starter.adapter.memory.MemoryConfiguration;
import io.github.archtiger.nut.lock.starter.adapter.redis.RedisConfiguration;
import io.github.archtiger.nut.lock.starter.registry.LockDefinitionRegistrar;
import io.github.archtiger.nut.lock.starter.adapter.zookeeper.ZookeeperConfiguration;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import io.github.archtiger.nut.lock.zookeeper.CuratorLockExecutor;
import io.github.archtiger.nut.lock.redis.RedissonLockExecutor;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.curator.framework.CuratorFramework;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockAutoConfiguration 的条件装配与模块缺失校验测试。
 *
 * @author LiXin
 * @since 2026/12/28
 */
class NutLockAutoConfigurationTest {

    private static final LockIdentity ORDER = LockIdentity.builder().namespace("order").parts(List.of("o1")).build();

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NutLockAutoConfiguration.class, MemoryConfiguration.class,
                    RedisConfiguration.class, ZookeeperConfiguration.class));

    @Test
    @DisplayName("选择redis但缺少lockRedis模块时启动失败并提示依赖")
    void failsForRedisBackendWithoutRedisModule() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=redis")
                .withClassLoader(new FilteredClassLoader(RedissonLockExecutor.class))
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("lock-redis"));
    }

    @Test
    @DisplayName("选择zookeeper但缺少lockZookeeper模块时启动失败并提示依赖")
    void failsForZookeeperBackendWithoutZookeeperModule() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=zookeeper")
                .withClassLoader(new FilteredClassLoader(CuratorLockExecutor.class))
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("lock-zookeeper"));
    }

    @Test
    @DisplayName("选择redis但缺少RedissonClient时启动失败并提示Bean")
    void failsForRedisBackendWithoutRedissonClientBean() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=redis")
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("plant-zen.nut.lock.backend=redis requires a RedissonClient bean"));
    }

    @Test
    @DisplayName("选择zookeeper但缺少CuratorFramework时启动失败并提示Bean")
    void failsForZookeeperBackendWithoutCuratorFrameworkBean() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=zookeeper")
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("plant-zen.nut.lock.backend=zookeeper requires a CuratorFramework bean"));
    }

    @Test
    @DisplayName("选择redis且依赖齐备时注册Redisson两层组件")
    void registersRedissonComponentsForRedisBackend() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=redis")
                .withBean(RedissonClient.class, () -> stub(RedissonClient.class))
                .run(context -> assertThat(context.getBean(NutLockComponents.class).executor())
                        .isInstanceOf(RedissonLockExecutor.class));
    }

    @Test
    @DisplayName("选择redis时不装配内存锁")
    void doesNotRegisterInMemoryComponentsForRedisBackend() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=redis")
                .withBean(RedissonClient.class, () -> stub(RedissonClient.class))
                .run(context -> assertThat(context).doesNotHaveBean(InMemoryLockExecutor.class));
    }

    @Test
    @DisplayName("选择zookeeper且依赖齐备时注册Curator两层组件")
    void registersCuratorComponentsForZookeeperBackend() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=zookeeper")
                .withBean(CuratorFramework.class, () -> stub(CuratorFramework.class))
                .run(context -> assertThat(context.getBean(NutLockComponents.class).executor())
                        .isInstanceOf(CuratorLockExecutor.class));
    }

    @Test
    @DisplayName("未配置backend时默认装配内存锁")
    void defaultsToInMemoryBackendWhenBackendIsAbsent() {
        contextRunner.run(context -> assertThat(context.getBean(NutLockComponents.class).executor())
                .isInstanceOf(InMemoryLockExecutor.class));
    }

    @Test
    @DisplayName("选择memory时注册内存两层组件")
    void registersInMemoryComponentsForMemoryBackend() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .run(context -> assertThat(context.getBean(NutLockComponents.class).executor())
                        .isInstanceOf(InMemoryLockExecutor.class));
    }

    @Test
    @DisplayName("backend取值非法时启动失败")
    void failsWhenBackendValueIsInvalid() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=mysql")
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("must be 'redis', 'zookeeper' or 'memory'"));
    }

    @Test
    @DisplayName("backend为null时启动失败并提示取值约束")
    void failsWhenBackendIsNullWithAllowedValues() {
        NutLockProperties properties = new NutLockProperties();
        properties.setBackend(null);
        assertThatThrownBy(() -> new NutLockAutoConfiguration(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("plant-zen.nut.lock.backend must be 'redis', 'zookeeper' or 'memory', but was: null");
    }

    @Test
    @DisplayName("默认时长配置取全局常量")
    void bindsGlobalDefaultProperties() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .run(context -> assertThat(context.getBean(NutLockProperties.class))
                        .extracting(NutLockProperties::getTimeout, NutLockProperties::getExpire)
                        .containsExactly(LockConstant.DEFAULT_TIMEOUT, LockConstant.DEFAULT_EXPIRE));
    }

    @Test
    @DisplayName("自定义时长配置绑定到属性")
    void bindsCustomProperties() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory",
                        "plant-zen.nut.lock.timeout=1000", "plant-zen.nut.lock.expire=5000")
                .run(context -> assertThat(context.getBean(NutLockProperties.class))
                        .extracting(NutLockProperties::getTimeout, NutLockProperties::getExpire)
                        .containsExactly(1000L, 5000L));
    }

    @Test
    @DisplayName("未配置key前缀时取框架兜底常量")
    void bindsDefaultKeyPrefixWhenAbsent() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .run(context -> assertThat(context.getBean(NutLockProperties.class).getKeyPrefix())
                        .isEqualTo(LockConstant.KEY_PREFIX));
    }

    @Test
    @DisplayName("自定义key前缀配置绑定到属性")
    void bindsCustomKeyPrefix() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory", "plant-zen.nut.lock.key-prefix=app")
                .run(context -> assertThat(context.getBean(NutLockProperties.class).getKeyPrefix())
                        .isEqualTo("app"));
    }

    @Test
    @DisplayName("memory后端按自定义key前缀生成key")
    void appliesCustomKeyPrefixToMemoryFormatter() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory", "plant-zen.nut.lock.key-prefix=app")
                .run(context -> assertThat(context.getBean(NutLockComponents.class).formatter().format(ORDER))
                        .startsWith("app:order:"));
    }

    @Test
    @DisplayName("redis后端按自定义key前缀生成key")
    void appliesCustomKeyPrefixToRedisFormatter() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=redis", "plant-zen.nut.lock.key-prefix=app")
                .withBean(RedissonClient.class, () -> stub(RedissonClient.class))
                .run(context -> assertThat(context.getBean(NutLockComponents.class).formatter().format(ORDER))
                        .startsWith("app:order:"));
    }

    @Test
    @DisplayName("zookeeper后端按自定义key前缀生成路径")
    void appliesCustomKeyPrefixToZookeeperFormatter() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=zookeeper", "plant-zen.nut.lock.key-prefix=app")
                .withBean(CuratorFramework.class, () -> stub(CuratorFramework.class))
                .run(context -> assertThat(context.getBean(NutLockComponents.class).formatter().format(ORDER))
                        .startsWith("/app/order/"));
    }

    @Test
    @DisplayName("key前缀为空白时回退框架兜底常量")
    void fallsBackToDefaultKeyPrefixWhenBlank() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory", "plant-zen.nut.lock.key-prefix=   ")
                .run(context -> assertThat(context.getBean(NutLockComponents.class).formatter().format(ORDER))
                        .startsWith(LockConstant.KEY_PREFIX + ":order:"));
    }

    @Test
    @DisplayName("LockDefinitionBean自动注册到缓存")
    void registersDefinitionBeanIntoCacheAutomatically() {
        AutoRegisteredLockDefinition bean = new AutoRegisteredLockDefinition();
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(AutoRegisteredLockDefinition.class, () -> bean)
                .run(context -> assertThat(LockDefinition.get(AutoRegisteredLockDefinition.class).instance()).isSameAs(bean));
    }

    @Test
    @DisplayName("已手动注册的锁定义与同类型Bean并存时启动失败")
    void failsWhenManualRegistrationConflictsWithBean() {
        ManualRegisteredLockDefinition manual = new ManualRegisteredLockDefinition();
        LockDefinition.register(ManualRegisteredLockDefinition.class, () -> manual);
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(ManualRegisteredLockDefinition.class, ManualRegisteredLockDefinition::new)
                .run(context -> assertThat(context.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("LockDefinition is already registered"));
    }

    @Test
    @DisplayName("CGLIB代理的LockDefinitionBean正常注册并保留泛型")
    void registersCglibProxyDefinitionBeanAndPreservesGenerics() {
        ProxyFactory factory = new ProxyFactory(new CglibLockImpl());
        factory.setProxyTargetClass(true);
        factory.addAdvice(passthrough());
        CglibLockImpl proxy = (CglibLockImpl) factory.getProxy();
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(CglibLockImpl.class, () -> proxy)
                .run(context -> {
                    assertThat(LockDefinition.get(CglibLockImpl.class).instance()).isSameAs(proxy);
                    assertThat(LockDefinition.getOrThrow(CglibLockImpl.class).parameterType()).isEqualTo(String.class);
                });
    }

    @Test
    @DisplayName("JDK代理按目标实现类注册并保留泛型")
    void registersJdkProxyByTargetClassAndPreservesGenerics() {
        ProxyFactory factory = new ProxyFactory(new TypedLockImpl());
        factory.setInterfaces(TypedLockApi.class);
        factory.addAdvice(passthrough());
        TypedLockApi proxy = (TypedLockApi) factory.getProxy();
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(TypedLockApi.class, () -> proxy)
                .run(context -> {
                    assertThat(LockDefinition.get(TypedLockImpl.class).instance()).isSameAs(proxy);
                    assertThat(LockDefinition.getOrThrow(TypedLockImpl.class).parameterType()).isEqualTo(String.class);
                });
    }

    @Test
    @DisplayName("JDK代理实现裸接口时仍按目标实现类注册并保留泛型")
    void registersJdkProxyBareInterfaceByTargetClassAndPreservesGenerics() {
        ProxyFactory factory = new ProxyFactory(new RawJdkLockImpl());
        factory.setInterfaces(LockDefinition.class);
        factory.addAdvice(passthrough());
        LockDefinition<?> proxy = (LockDefinition<?>) factory.getProxy();
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(LockDefinition.class, () -> proxy)
                .run(context -> {
                    assertThat(LockDefinition.get(RawJdkLockImpl.class).instance()).isSameAs(proxy);
                    assertThat(LockDefinition.getOrThrow(RawJdkLockImpl.class).parameterType()).isEqualTo(String.class);
                });
    }

    @Test
    @DisplayName("裸实现LockDefinition的Bean启动失败")
    void failsOnRawLockDefinitionBean() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean(RawDeclarationLockDefinition.class, RawDeclarationLockDefinition::new)
                .run(context -> assertThat(context.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Cannot resolve LockDefinition parameter type"));
    }

    @Test
    @DisplayName("同类型多个LockDefinitionBean启动失败")
    void failsOnMultipleDefinitionBeansOfSameType() {
        contextRunner
                .withPropertyValues("plant-zen.nut.lock.backend=memory")
                .withBean("firstAutoRegistered", DuplicateBeanLockDefinition.class, DuplicateBeanLockDefinition::new)
                .withBean("secondAutoRegistered", DuplicateBeanLockDefinition.class, DuplicateBeanLockDefinition::new)
                .run(context -> assertThat(context.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("LockDefinition is already registered: "
                                + DuplicateBeanLockDefinition.class.getName())
                        .hasMessageContaining("first registered at")
                        .hasMessageContaining("duplicate at"));
    }

    private static MethodInterceptor passthrough() {
        return invocation -> invocation.proceed();
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> null));
    }

    static final class AutoRegisteredLockDefinition implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("自动注册").namespace("auto")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static final class DuplicateBeanLockDefinition implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("重复Bean").namespace("duplicate-bean")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static final class ManualRegisteredLockDefinition implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("手动注册").namespace("manual")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static class CglibLockImpl implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("CGLIB").namespace("cglib")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    interface TypedLockApi extends LockDefinition<String> {
    }

    static final class TypedLockImpl implements TypedLockApi {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("类型化接口").namespace("typed")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static final class RawJdkLockImpl implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("裸接口").namespace("raw")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    /** 未声明泛型实参的裸实现，用于验证声明类型泛型不可解析时启动失败。 */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static final class RawDeclarationLockDefinition implements LockDefinition {
        @Override
        public LockSpec spec() {
            return LockSpec.builder().description("裸实现").namespace("raw-declaration")
                    .partsCalculator(p -> List.of(String.valueOf(p)))
                    .build();
        }
    }
}
