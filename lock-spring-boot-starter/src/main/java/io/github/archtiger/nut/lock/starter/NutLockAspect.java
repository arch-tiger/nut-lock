package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.NutLockMethodResolver;
import io.github.archtiger.nut.lock.core.NutLockTemplate;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.lang.reflect.Method;

/**
 * 拦截容器内 {@code @NutLock} 方法，经 NutLockMethodResolver 组装后由 NutLockTemplate 加锁执行。
 *
 * @author LiXin
 * @since 2026/12/29
 */
@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class NutLockAspect {

    private final LockAcquirer acquirer;
    private final NutLockProperties properties;

    public NutLockAspect(LockAcquirer acquirer, NutLockProperties properties) {
        this.acquirer = acquirer;
        this.properties = properties;
    }

    /**
     * 加锁执行目标方法：业务异常沿 try-with-resources 原样传播，锁释放后再向外抛出。
     */
    @Around("@annotation(io.github.archtiger.nut.lock.core.NutLock)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        final Method method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) joinPoint.getSignature()).getMethod(),
                AopUtils.getTargetClass(joinPoint.getTarget()));
        final LockProperties defaults = new LockProperties(properties.getTimeout(), properties.getExpire());
        final NutLockTemplate.Builder builder = NutLockMethodResolver.resolve(acquirer, defaults, method, joinPoint.getArgs());
        return builder.run(() -> {
            try {
                return joinPoint.proceed();
            } catch (Throwable e) {
                throw sneakyThrow(e);
            }
        });
    }

    /**
     * 让 Supplier 内的受检异常原样穿过：受检异常仅编译期校验，擦除后可直接抛出。
     */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneakyThrow(Throwable e) throws E {
        throw (E) e;
    }
}
