package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.NutLockMethodResolver;
import io.github.archtiger.nut.lock.core.NutLockTemplate;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.Pointcut;
import org.springframework.aop.support.AbstractPointcutAdvisor;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.aop.support.annotation.AnnotationMethodMatcher;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;

import java.lang.reflect.Method;

/**
 * {@link NutLock} 切面：标准 Spring PointcutAdvisor Bean，不依赖 AspectJ。
 *
 * <p>注解定位用 Spring 原生 {@link MergedAnnotations} 沿类型层级查找，就近优先（整体替换，不是属性合并）。
 * 查找顺序（按 distance 就近）：当前类方法自身注解 → 父类链 → 接口方法，与 Spring 事务注解的层级语义一致。
 * 该顺序正好满足本切面的需求：实现类/子类注解始终覆盖父类与接口注解，父类又优先于接口，
 * 无需手写层级遍历。形参名按「声明注解的方法」（{@link MergedAnnotation#getSource()} 返回的方法）解析，
 * 而不是 {@code invocation.getMethod()} —— JDK 代理下后者是接口方法、CGLIB 下是实现类方法，
 * 两者形参名可能不同，不处理会静默取错值。
 *
 * <p>本切面不额外做缓存：继承链查找的开销主要在反射（方法数组、直接声明注解数组），
 * Spring {@code MergedAnnotations} 底层已用软引用缓存这些反射结果；
 * 稳态期 JIT 又会将「已知方法 → 解析结果」折叠为常量。
 * 外层再缓存一次的边际收益趋近于零，故保持无缓存实现。
 *
 * <p>锁必须包在事务外层：拿锁 → 开事务 → 提交 → 放锁；切面 Order 由 {@link NutLockProperties#getOrder()} 配置，
 * 默认略高于默认优先级的事务通知。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public class NutLockAspect extends AbstractPointcutAdvisor implements MethodInterceptor {

    private static final AnnotationMethodMatcher MATCHER =
            new AnnotationMethodMatcher(NutLock.class, true);
    private static final Pointcut POINTCUT = new StaticMethodMatcherPointcut() {
        @Override
        public boolean matches(Method method, Class<?> targetClass) {
            return MATCHER.matches(method, targetClass);
        }
    };

    private final NutLockProperties properties;
    private final LockLayers layers;

    public NutLockAspect(NutLockProperties properties, LockLayers layers) {
        this.properties = properties;
        this.layers = layers;
        setOrder(properties.getOrder());
    }

    @Override
    public Pointcut getPointcut() {
        return POINTCUT;
    }

    @Override
    public Advice getAdvice() {
        return this;
    }

    @Override
    public boolean isPerInstance() {
        return false;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Object target = invocation.getThis();
        Class<?> targetClass = (target == null) ? null : AopUtils.getTargetClass(target);
        Resolved resolved = resolveAnnotation(invocation.getMethod(), targetClass);
        if (resolved == null) {
            return invocation.proceed();
        }
        LockProperties defaults = LockProperties.builder()
                .timeout(properties.getTimeout())
                .expire(properties.getExpire())
                .build();
        // 第三参数是「声明注解的方法」，形参名以它为准，不是 invocation.getMethod()。
        LockRequest request = NutLockMethodResolver.resolve(
                resolved.annotation(), defaults, resolved.declaringMethod(), invocation.getArguments());
        return assemble(request).run(() -> {
            try {
                return invocation.proceed();
            } catch (Throwable e) {
                throw sneakyThrow(e);
            }
        });
    }

    // ────────────────────────── 注解定位 ──────────────────────────

    /** 注解 + 声明它的方法；后者用于形参名解析。 */
    private record Resolved(NutLock annotation, Method declaringMethod) {
    }

    /**
     * 沿类型层级就近查找 {@link NutLock}：当前类方法自身注解 → 父类链 → 接口方法，先命中者胜出。
     * 该顺序由 Spring {@code TYPE_HIERARCHY} 按 distance 就近保证，正好满足「实现类优先、父类优先于接口」，
     * 无需手写层级遍历。{@link MergedAnnotation#getSource()} 返回真正声明注解的方法，形参名按它解析，
     * 避免 JDK 代理下误用实现类方法形参名。
     *
     * <p>不做外层缓存：Spring 底层已缓存反射结果，稳态期 JIT 折叠为常量，外层缓存边际收益趋近于零。
     *
     * @param method      调用方传入的方法（可能是接口方法）
     * @param targetClass 目标类，用于定位最具体方法；为 null 时直接以 method 为准
     */
    private static Resolved resolveAnnotation(Method method, Class<?> targetClass) {
        if (method == null) {
            return null;
        }
        Method specific = (targetClass == null)
                ? method
                : AopUtils.getMostSpecificMethod(method, targetClass);
        MergedAnnotation<NutLock> merged = MergedAnnotations.from(
                specific, MergedAnnotations.SearchStrategy.TYPE_HIERARCHY).get(NutLock.class);
        if (!merged.isPresent()) {
            return null;
        }
        Object source = merged.getSource();
        if (!(source instanceof Method declaringMethod)) {
            return null;
        }
        return new Resolved(merged.synthesize(), declaringMethod);
    }

    // ────────────────────────── 模板组装 ──────────────────────────

    private NutLockTemplate.Builder assemble(LockRequest request) {
        NutLockTemplate.DefineStep defineStep = NutLockTemplate.begin()
                .formatter(layers.formatter())
                .executor(layers.executor());
        for (LockDefinitionBinding<?> binding : request.bindings()) {
            defineStep = defineStep.define(binding);
        }
        return ((NutLockTemplate.PropertiesStep) defineStep).properties(request.properties());
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneakyThrow(Throwable e) throws E {
        throw (E) e;
    }
}
