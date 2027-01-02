package io.github.archtiger.nut.lock.starter.aop;

import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockAutoConfiguration;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockComponents;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties;
import io.github.archtiger.nut.lock.starter.adapter.memory.MemoryConfiguration;

import io.github.archtiger.nut.lock.core.annotation.Item;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor;
import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockItem;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;
import org.aopalliance.intercept.MethodInvocation;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.Pointcut;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.io.IOException;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NutLockAspect 的 @NutLock AOP 拦截与切面顺序测试。
 *
 * @author LiXin
 * @since 2026/12/29
 */
class NutLockAspectTest {

    private static final LockIdentity ORDER = LockIdentity.builder().namespace("order").parts(List.of("o1")).build();
    private static final LockIdentity STOCK = LockIdentity.builder().namespace("stock").parts(List.of("o1")).build();
    private static final InMemoryKeyFormatter FORMATTER = new InMemoryKeyFormatter();

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AopAutoConfiguration.class, NutLockAutoConfiguration.class,
                    MemoryConfiguration.class))
            .withUserConfiguration(TestConfig.class);

    @BeforeAll
    static void registerDefinitions() {
        LockDefinition.register(OrderLock.class, OrderLock::new);
        LockDefinition.register(StockLock.class, StockLock::new);
    }

    @Test
    @DisplayName("单锁方法被自动拦截并组装单锁信息")
    void interceptsSingleLockMethodAndBuildsSingleLockInfo() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThat(service.single("o1")).isEqualTo("o1");
            assertThat(context.getBean(CapturingExecutor.class).bundles)
                    .singleElement()
                    .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                            .containsExactly(FORMATTER.format(ORDER)));
        });
    }

    @Test
    @DisplayName("联锁按声明顺序拦截")
    void interceptsMultiLockInDeclarationOrder() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            service.multi("o1", "s1");
            assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).items().stream().map(LockItem::key).toList())
                    .containsExactly(FORMATTER.format(ORDER),
                            FORMATTER.format(LockIdentity.builder().namespace("stock").parts(List.of("s1")).build()));
        });
    }

    @Test
    @DisplayName("切面使用全局默认时长")
    void usesGlobalDefaultPropertiesInAspect() {
        contextRunner.withPropertyValues("plant-zen.nut.lock.timeout=1000", "plant-zen.nut.lock.expire=5000")
                .run(context -> {
                    context.getBean(TargetService.class).single("o1");
                    LockBundle bundle = context.getBean(CapturingExecutor.class).bundles.get(0);
                    assertThat(bundle.properties().timeout()).isEqualTo(1000);
                    assertThat(bundle.properties().expire()).isEqualTo(5000);
                });
    }

    @Test
    @DisplayName("注解时长覆盖全局默认时长")
    void annotationPropertiesOverrideGlobalProperties() {
        contextRunner.withPropertyValues("plant-zen.nut.lock.timeout=1000", "plant-zen.nut.lock.expire=5000")
                .run(context -> {
                    context.getBean(TargetService.class).customProperties("o1");
                    LockBundle bundle = context.getBean(CapturingExecutor.class).bundles.get(0);
                    assertThat(bundle.properties().timeout()).isEqualTo(200);
                    assertThat(bundle.properties().expire()).isEqualTo(600);
                });
    }

    @Test
    @DisplayName("业务受检异常原样传播并释放锁")
    void propagatesCheckedBusinessExceptionAndReleasesLock() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThatThrownBy(() -> service.throwsChecked("o1"))
                    .isInstanceOf(IOException.class)
                    .hasMessage("boom");
            assertThat(tryAcquireAsync(context.getBean(NutLockComponents.class).executor(), ORDER).get(2, TimeUnit.SECONDS)).isTrue();
        });
    }

    @Test
    @DisplayName("锁定义未注册时业务方法不执行")
    void skipsBusinessMethodWhenDefinitionIsUnregistered() {
        contextRunner.run(context -> {
            TargetService service = context.getBean(TargetService.class);
            assertThatThrownBy(() -> service.withUnregistered("o1"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LockDefinition is not registered");
            assertThat(service.executed).isFalse();
        });
    }

    @Test
    @DisplayName("切面优先于事务通知执行")
    void ordersAspectBeforeTransactionAdvice() {
        contextRunner.run(context -> {
            context.getBean(TargetService.class).withTx("o1");
            assertThat(TransactionAspect.lockHeldDuringTransaction).isTrue();
        });
    }

    @Test
    @DisplayName("JDK接口代理下实现类方法注解生效")
    void resolvesImplementationAnnotationUnderJdkProxy() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(Api.class, ApiImpl::new)
                .run(context -> {
                    assertThat(context.getBean(Api.class).execute("o1")).isEqualTo("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    @Test
    @DisplayName("接口方法注解在JDK代理下生效")
    void resolvesInterfaceAnnotationUnderJdkProxy() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(AnnotatedApi.class, AnnotatedApiImpl::new)
                .run(context -> {
                    context.getBean(AnnotatedApi.class).annotated("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    @Test
    @DisplayName("接口方法注解在CGLIB代理下生效")
    void resolvesInterfaceAnnotationUnderCglibProxy() {
        contextRunner.withBean(AnnotatedApiImpl.class, AnnotatedApiImpl::new)
                .run(context -> {
                    context.getBean(AnnotatedApiImpl.class).annotated("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    @Test
    @DisplayName("实现类注解优先于接口注解")
    void prefersImplementationAnnotationOverInterfaceAnnotation() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(AnnotatedApi.class, OverridingApiImpl::new)
                .run(context -> {
                    context.getBean(AnnotatedApi.class).annotated("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).items().stream()
                            .map(LockItem::key).toList()).containsExactly(FORMATTER.format(STOCK));
                });
    }

    @Test
    @DisplayName("实现类注解覆盖接口注解时长")
    void overridesInterfacePropertiesWithImplementationAnnotation() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(AnnotatedApi.class, OverridingApiImpl::new)
                .run(context -> {
                    context.getBean(AnnotatedApi.class).annotated("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).properties().timeout())
                            .isEqualTo(200);
                });
    }

    @Test
    @DisplayName("子类覆写注解优先于父类注解")
    void prefersSubclassOverriddenAnnotation() {
        contextRunner.withBean(LeafService.class, LeafService::new)
                .run(context -> {
                    context.getBean(LeafService.class).hierarchical("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).items().stream()
                            .map(LockItem::key).toList()).containsExactly(FORMATTER.format(STOCK));
                });
    }

    @Test
    @DisplayName("多层继承回退父类方法注解")
    void fallsBackToSuperclassMethodAnnotation() {
        contextRunner.withBean(InheritingService.class, InheritingService::new)
                .run(context -> {
                    context.getBean(InheritingService.class).hierarchical("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).properties().timeout())
                            .isEqualTo(1000);
                });
    }

    @Test
    @DisplayName("形参名按接口声明方法解析")
    void resolvesParameterNamesFromInterfaceMethod() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(NamedApi.class, NamedApiImpl::new)
                .run(context -> {
                    // 接口形参名为 orderId，实现类形参名为 rawId；注解与 paramName 写在接口上，
                    // 若按 invocation.getMethod()（实现类方法）解析形参名会直接抛 "Cannot find parameter"。
                    assertThat(context.getBean(NamedApi.class).load("o1")).isEqualTo("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    @Test
    @DisplayName("父类注解优先于接口注解")
    void prefersSuperclassAnnotationOverInterfaceAnnotation() {
        contextRunner.withBean(LegacyServiceImpl.class, LegacyServiceImpl::new)
                .run(context -> {
                    // 父类 execute 标注 StockLock，接口 execute 标注 OrderLock；当前类无注解，
                    // 按「父类链优先于接口」应命中父类的 StockLock。
                    context.getBean(LegacyServiceImpl.class).execute("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles.get(0).items().stream()
                            .map(LockItem::key).toList()).containsExactly(FORMATTER.format(STOCK));
                });
    }

    @Test
    @DisplayName("切点强制命中未注解方法时直接抛出状态异常")
    void rejectsUnannotatedMethodWhenPointcutForcesMatch() {
        contextRunner.withUserConfiguration(ForcedMatchConfig.class)
                .run(context -> {
                    TargetService service = context.getBean(TargetService.class);
                    assertThatThrownBy(service::unannotated)
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("Pointcut matched but @NutLock annotation not found");
                    assertThat(service.executed).isFalse();
                });
    }

    @Test
    @DisplayName("空方法调用直接抛出状态异常")
    void throwsOnNullMethodInvocation() {
        NutLockAspect aspect = new NutLockAspect(
                new NutLockProperties(), new NutLockComponents(FORMATTER, new InMemoryLockExecutor()));
        MethodInvocation invocation = new StubInvocation(null, null, new Object[0], () -> "ok");
        assertThatThrownBy(() -> aspect.invoke(invocation))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Method invocation method is null");
    }

    @Test
    @DisplayName("无目标实例时按方法自身注解解析")
    void resolvesFromMethodAnnotationWithoutTargetInstance() throws NoSuchMethodException {
        CapturingExecutor executor = new CapturingExecutor();
        NutLockAspect aspect = new NutLockAspect(new NutLockProperties(), new NutLockComponents(FORMATTER, executor));
        Method method = AnnotatedApi.class.getMethod("annotated", String.class);
        MethodInvocation invocation = new StubInvocation(method, null, new Object[]{"o1"}, () -> "o1");
        assertThat(aspect.invoke(invocation)).isEqualTo("o1");
        assertThat(executor.bundles).singleElement()
                .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                        .containsExactly(FORMATTER.format(ORDER)));
    }

    @Test
    @DisplayName("泛型桥接方法仍可解析接口注解")
    void resolvesInterfaceAnnotationOnBridgeMethod() {
        contextRunner.withBean(GenericApi.class, StringHandler::new)
                .run(context -> {
                    assertThat(context.getBean(GenericApi.class).handle("o1")).isEqualTo("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    @Test
    @DisplayName("目标为JDK动态代理时仍可解析接口注解")
    void resolvesInterfaceAnnotationOnJdkDynamicProxy() {
        contextRunner.withPropertyValues("spring.aop.proxy-target-class=false")
                .withBean(AnnotatedApi.class, () -> (AnnotatedApi) Proxy.newProxyInstance(
                        AnnotatedApi.class.getClassLoader(),
                        new Class<?>[]{AnnotatedApi.class},
                        (proxy, method, args) -> method.invoke(new AnnotatedApiImpl(), args)))
                .run(context -> {
                    assertThat(context.getBean(AnnotatedApi.class).annotated("o1")).isEqualTo("o1");
                    assertThat(context.getBean(CapturingExecutor.class).bundles).singleElement()
                            .satisfies(bundle -> assertThat(bundle.items().stream().map(LockItem::key).toList())
                                    .containsExactly(FORMATTER.format(ORDER)));
                });
    }

    private static CompletableFuture<Boolean> tryAcquireAsync(LockExecutor executor, LockIdentity identity) {
        return CompletableFuture.supplyAsync(() -> {
            String key = FORMATTER.format(identity);
            String planText = "namespace=" + identity.namespace() + ", parts=" + identity.parts() + " (" + key + ")";
            DistributedLock lock = executor.execute(LockBundle.builder()
                    .items(List.of(new LockItem(key, planText)))
                    // 模拟上层 Calculator 下发终态值：expire=0 回退全局默认租期。
                    .properties(LockProperties.builder().timeout(1).expire(LockConstant.DEFAULT_EXPIRE).build())
                    .planText(planText)
                    .build());
            lock.lock();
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
        CapturingExecutor capturingExecutor() {
            return new CapturingExecutor();
        }

        @Bean
        @Primary
        NutLockComponents capturingLayers(CapturingExecutor executor) {
            return new NutLockComponents(FORMATTER, executor);
        }

        @Bean
        TargetService targetService() {
            return new TargetService();
        }

        @Bean
        TransactionAspect transactionAspect(NutLockComponents components) {
            return new TransactionAspect(components);
        }
    }

    static final class CapturingExecutor extends InMemoryLockExecutor {
        private final List<LockBundle> bundles = new ArrayList<>();

        @Override
        public DistributedLock execute(LockBundle bundle) {
            this.bundles.add(bundle);
            return super.execute(bundle);
        }
    }

    @Aspect
    @Order(Ordered.LOWEST_PRECEDENCE)
    static class TransactionAspect {
        static volatile boolean lockHeldDuringTransaction;

        private final NutLockComponents components;

        TransactionAspect(NutLockComponents components) {
            this.components = components;
        }

        @Around("execution(* io.github.archtiger.nut.lock.starter.aop.NutLockAspectTest.TargetService.withTx(..))")
        public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
            try {
                lockHeldDuringTransaction = !tryAcquireAsync(components.executor(), ORDER)
                        .get(2, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                lockHeldDuringTransaction = true;
            }
            return joinPoint.proceed();
        }
    }

    static class TargetService {
        volatile boolean executed;

        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        String single(String orderId) {
            return orderId;
        }

        @NutLock({
                @Item(definition = OrderLock.class, paramName = "orderId"),
                @Item(definition = StockLock.class, paramName = "skuId")
        })
        String multi(String orderId, String skuId) {
            return orderId + ":" + skuId;
        }

        @NutLock(value = {@Item(definition = OrderLock.class, paramName = "orderId")},
                timeout = 200, expire = 600)
        String customProperties(String orderId) {
            return orderId;
        }

        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        String throwsChecked(String orderId) throws IOException {
            throw new IOException("boom");
        }

        @NutLock({@Item(definition = UnregisteredLock.class, paramName = "orderId")})
        String withUnregistered(String orderId) {
            executed = true;
            return orderId;
        }

        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        String withTx(String orderId) {
            return orderId;
        }

        String unannotated() {
            executed = true;
            return "plain";
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class ForcedMatchConfig {
        @Bean
        NutLockAspect forcedMatchAspect(NutLockProperties properties, NutLockComponents components) {
            return new ForcedMatchAspect(properties, components);
        }
    }

    /** 异常配置：切点放大到匹配未注解方法，验证注解缺失时必然失败而非静默放行。 */
    static class ForcedMatchAspect extends NutLockAspect {
        ForcedMatchAspect(NutLockProperties properties, NutLockComponents components) {
            super(properties, components);
        }

        @Override
        @NonNull
        public Pointcut getPointcut() {
            return new StaticMethodMatcherPointcut() {
                @Override
                public boolean matches(@NonNull Method method, @NonNull Class<?> targetClass) {
                    return "unannotated".equals(method.getName());
                }
            };
        }
    }

    private static final class StubInvocation implements MethodInvocation {
        private final Method method;
        private final Object target;
        private final Object[] arguments;
        private final Supplier<Object> proceed;

        StubInvocation(Method method, Object target, Object[] arguments, Supplier<Object> proceed) {
            this.method = method;
            this.target = target;
            this.arguments = arguments;
            this.proceed = proceed;
        }

        @Override
        public Method getMethod() {
            return method;
        }

        @Override
        public Object[] getArguments() {
            return arguments;
        }

        @Override
        public Object proceed() {
            return proceed.get();
        }

        @Override
        public Object getThis() {
            return target;
        }

        @Override
        public AccessibleObject getStaticPart() {
            throw new UnsupportedOperationException();
        }
    }

    interface GenericApi<T> {
        @NutLock({@Item(definition = OrderLock.class, paramName = "value")})
        String handle(T value);
    }

    static class StringHandler implements GenericApi<String> {
        @Override
        public String handle(String value) {
            return value;
        }
    }

    interface Api {
        String execute(String orderId);
    }

    static class ApiImpl implements Api {
        @Override
        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        public String execute(String orderId) {
            return orderId;
        }
    }

    interface AnnotatedApi {
        @NutLock(value = {@Item(definition = OrderLock.class, paramName = "orderId")}, timeout = 1000, expire = 2000)
        String annotated(String orderId);
    }

    static class AnnotatedApiImpl implements AnnotatedApi {
        @Override
        public String annotated(String orderId) {
            return orderId;
        }
    }

    static class OverridingApiImpl implements AnnotatedApi {
        @Override
        @NutLock(value = {@Item(definition = StockLock.class, paramName = "orderId")}, timeout = 200, expire = 600)
        public String annotated(String orderId) {
            return orderId;
        }
    }

    static class BaseService {
        @NutLock(value = {@Item(definition = OrderLock.class, paramName = "orderId")}, timeout = 1000, expire = 2000)
        public String hierarchical(String orderId) {
            return orderId;
        }
    }

    static class MiddleService extends BaseService {
    }

    static class LeafService extends MiddleService {
        @Override
        @NutLock(value = {@Item(definition = StockLock.class, paramName = "orderId")}, timeout = 200, expire = 600)
        public String hierarchical(String orderId) {
            return orderId;
        }
    }

    static class InheritingService extends MiddleService {
    }

    interface NamedApi {
        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        String load(String orderId);
    }

    static class NamedApiImpl implements NamedApi {
        @Override
        public String load(String rawId) {
            return rawId;
        }
    }

    interface LegacyApi {
        @NutLock({@Item(definition = OrderLock.class, paramName = "orderId")})
        String execute(String orderId);
    }

    static class LegacyBase {
        @NutLock({@Item(definition = StockLock.class, paramName = "orderId")})
        public String execute(String orderId) {
            return orderId;
        }
    }

    static class LegacyServiceImpl extends LegacyBase implements LegacyApi {
    }

    static final class OrderLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("订单").namespace("order")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static final class StockLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("库存").namespace("stock")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }

    static final class UnregisteredLock implements LockDefinition<String> {
        @Override
        public LockSpec<String> spec() {
            return LockSpec.<String>builder().description("未注册").namespace("unregistered")
                    .partsCalculator(p -> List.of(p))
                    .build();
        }
    }
}
