package io.github.archtiger.nut.lock.starter.aop;

import io.github.archtiger.nut.lock.core.NutLockMethodResolver;
import io.github.archtiger.nut.lock.core.NutLockTemplate;
import io.github.archtiger.nut.lock.core.annotation.NutLock;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockComponents;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.jspecify.annotations.NonNull;
import org.springframework.aop.Pointcut;
import org.springframework.aop.support.AbstractPointcutAdvisor;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.aop.support.annotation.AnnotationMethodMatcher;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;

import java.lang.reflect.Method;

/**
 * {@link NutLock} 切面：标准 Spring PointcutAdvisor Bean，不依赖 AspectJ。
 *
 * <p>注解定位用 Spring 原生 {@link MergedAnnotations} 沿类型层级查找，就近优先（整体替换，不是属性合并）。
 * 查找顺序（按 distance 就近）：当前类方法自身注解 → 父类链 → 接口方法，与 Spring 事务注解的层级语义一致。
 * 该顺序正好满足本切面的需求：实现类/子类注解始终覆盖父类与接口注解，父类又优先于接口，
 * 子类注解未声明的时长不继承上层注解，按「注解 > 全局配置 > 框架默认」回落。
 * 形参名按「声明注解的方法」（{@link MergedAnnotation#getSource()} 返回的方法）解析，
 * 而不是 {@code invocation.getMethod()} —— JDK 代理下后者是接口方法、CGLIB 下是实现类方法，
 * 两者形参名可能不同，不处理会静默取错值。
 *
 * <p>本切面不额外做缓存：Spring 底层已用软引用缓存元素的直接注解数组、基础类型方法数组与注解类型映射，
 * 单次调用仅多一次 {@code MergedAnnotations} 创建与层级查找，外层缓存的边际收益趋近于零，故保持无缓存实现。
 *
 * <p>锁必须包在事务外层：拿锁 → 开事务 → 提交 → 放锁。顺序遵循 Spring 显式 Order 契约，
 * 构造期固定 {@code Ordered.LOWEST_PRECEDENCE - 1}，高于事务通知默认的 {@code LOWEST_PRECEDENCE}；
 * 不开放配置、也不运行期探测容器内其他 Advisor，避免 Advisor 之间相互依赖导致排序结果不可预期。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public class NutLockAspect extends AbstractPointcutAdvisor implements MethodInterceptor {

    private static final AnnotationMethodMatcher MATCHER =
            new AnnotationMethodMatcher(NutLock.class, true);
    private static final Pointcut POINTCUT = new StaticMethodMatcherPointcut() {
        @Override
        public boolean matches(@NonNull Method method, @NonNull Class<?> targetClass) {
            return MATCHER.matches(method, targetClass);
        }
    };

    private final NutLockProperties properties;
    private final NutLockComponents components;

    public NutLockAspect(NutLockProperties properties, NutLockComponents components) {
        this.properties = properties;
        this.components = components;
        // 显式 Order：值越小越靠外，略高于默认优先级事务通知（Ordered.LOWEST_PRECEDENCE）。
        setOrder(Ordered.LOWEST_PRECEDENCE - 1);
    }

    @Override
    @NonNull
    public Pointcut getPointcut() {
        return POINTCUT;
    }

    @Override
    @NonNull
    public Advice getAdvice() {
        return this;
    }

    @Override
    public boolean isPerInstance() {
        return false;
    }

    @Override
    public Object invoke(MethodInvocation invocation) {
        Object target = invocation.getThis();
        Class<?> targetClass = (target == null) ? null : AopUtils.getTargetClass(target);
        Resolved resolved = resolveAnnotation(invocation.getMethod(), targetClass);
        // 全局默认时长来自 Spring 配置； resolver 按「注解 > 全局配置 > 框架默认」解析终态时长。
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

    /**
     * 注解 + 声明它的方法。
     *
     * @param annotation      命中的锁注解
     * @param declaringMethod 声明该注解的方法，用于形参名解析
     */
    private record Resolved(NutLock annotation, Method declaringMethod) {
    }

    /**
     * 沿类型层级就近查找 {@link NutLock}：当前类方法自身注解 → 父类链 → 接口方法，先命中者胜出。
     * 该顺序由 Spring {@code TYPE_HIERARCHY} 按 distance 就近保证，正好满足「实现类优先、父类优先于接口」，
     * 无需手写层级遍历。{@link MergedAnnotation#getSource()} 返回真正声明注解的方法，形参名按它解析，
     * 避免 JDK 代理下误用实现类方法形参名。
     *
     * @param method      调用方传入的方法（可能是接口方法）
     * @param targetClass 目标类，用于定位最具体方法；为 null 时直接以 method 为准
     * @return 非空解析结果，注解与声明注解的方法均非 null
     * @throws IllegalStateException 方法为空、切点命中但找不到 {@link NutLock}、或注解来源不是方法时抛出，不返回 null
     */
    private static Resolved resolveAnnotation(Method method, Class<?> targetClass) {
        if (method == null) {
            // invocation.getMethod() 不可能为 null，走到这里说明 AOP 调用链异常。
            throw new IllegalStateException("Method invocation method is null");
        }
        Method specific = (targetClass == null)
                ? method
                : AopUtils.getMostSpecificMethod(method, targetClass);
        MergedAnnotation<NutLock> merged = MergedAnnotations.from(
                specific, MergedAnnotations.SearchStrategy.TYPE_HIERARCHY).get(NutLock.class);
        if (!merged.isPresent()) {
            // 切点已保证 @NutLock 存在，走到这里说明切点与查找行为出现偏差，直接炸出避免静默跳过加锁。
            throw new IllegalStateException("Pointcut matched but @NutLock annotation not found: " + specific);
        }
        Object source = merged.getSource();
        if (!(source instanceof Method declaringMethod)) {
            // 切点匹配的是方法级注解，source 必然是 Method；走到这里说明注解被错误地标注在非方法元素上。
            throw new IllegalStateException("@NutLock source is not a method: " + source);
        }
        return new Resolved(merged.synthesize(), declaringMethod);
    }

    // ────────────────────────── 模板组装 ──────────────────────────

    private NutLockTemplate.Builder assemble(LockRequest request) {
        NutLockTemplate.DefineStep defineStep = NutLockTemplate.begin()
                .formatter(components.formatter())
                .executor(components.executor());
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
