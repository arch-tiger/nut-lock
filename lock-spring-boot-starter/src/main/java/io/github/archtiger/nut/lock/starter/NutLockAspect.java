package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.NutLockMethodResolver;
import io.github.archtiger.nut.lock.core.NutLockTemplate;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockPlan;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.lang.reflect.Method;

/**
 * 拦截容器内 {@code @NutLock} 方法，经 NutLockMethodResolver 解析后自行组装 NutLockTemplate 加锁执行。
 *
 * @author LiXin
 * @since 2026/12/29
 */
@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class NutLockAspect {

    private final LockLayers layers;
    private final NutLockProperties properties;

    public NutLockAspect(LockLayers layers, NutLockProperties properties) {
        this.layers = layers;
        this.properties = properties;
    }

    /**
     * 加锁执行目标方法：业务异常原样传播，finally 释放锁后再向外抛出。
     */
    @Around("@annotation(io.github.archtiger.nut.lock.core.annotation.NutLock)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        final Method method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) joinPoint.getSignature()).getMethod(),
                AopUtils.getTargetClass(joinPoint.getTarget()));
        final LockProperties defaults = LockProperties.builder()
                .timeout(properties.getTimeout())
                .expire(properties.getExpire())
                .build();
        final LockPlan plan = NutLockMethodResolver.resolve(defaults, method, joinPoint.getArgs());
        return assemble(plan).run(() -> {
            try {
                return joinPoint.proceed();
            } catch (Throwable e) {
                throw sneakyThrow(e);
            }
        });
    }

    /**
     * 按锁方案自行组装模板：解析期已校验 definition 与参数类型，此处擦除泛型安全。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private NutLockTemplate.Builder assemble(LockPlan plan) {
        NutLockTemplate.DefineStep step = NutLockTemplate.with(layers.formatter(), layers.executor());
        NutLockTemplate.PropertiesStep propertiesStep = null;
        for (LockDefinitionBinding binding : plan.bindings()) {
            propertiesStep = step.define((LockDefinition) binding.definition(), binding.param());
            step = propertiesStep;
        }
        return propertiesStep.properties(plan.properties());
    }

    /**
     * 让 Supplier 内的受检异常原样穿过：受检异常仅编译期校验，擦除后可直接抛出。
     */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneakyThrow(Throwable e) throws E {
        throw (E) e;
    }
}
