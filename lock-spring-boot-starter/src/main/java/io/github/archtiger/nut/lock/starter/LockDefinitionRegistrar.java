package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.jspecify.annotations.NonNull;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 收集容器中所有 {@link LockDefinition} Bean 并注册到锁定义缓存，避免应用手动调用 {@link LockDefinition#register}。
 * <p>
 * 候选声明类型按目标实现类与代理实现的接口顺序尝试，要求实例可强转且锁参数泛型可解析；
 * 已手动注册过的类型由 {@link LockDefinition#register} 快路径直接复用，本注册器只对未注册的类型补登。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public class LockDefinitionRegistrar implements SmartInitializingSingleton, ApplicationContextAware {

    private ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void afterSingletonsInstantiated() {
        Map<String, LockDefinition> beans = applicationContext.getBeansOfType(LockDefinition.class);
        for (LockDefinition definition : beans.values()) {
            boolean registered = false;
            for (Class<?> candidate : candidates(definition)) {
                if (!candidate.isInstance(definition)) {
                    continue;
                }
                try {
                    LockDefinition.register((Class) candidate, () -> definition);
                    registered = true;
                    break;
                } catch (IllegalStateException e) {
                    // 该声明类型的泛型不可解析，继续尝试下一个候选
                }
            }
            if (!registered) {
                throw new IllegalStateException("Cannot register LockDefinition bean: no declared type with resolvable parameter type: "
                        + definition.getClass().getName());
            }
        }
    }

    /**
     * 给出可作为缓存 key 的声明类型：目标实现类优先，其后为代理实现的业务接口。
     */
    private static List<Class<?>> candidates(LockDefinition<?> definition) {
        List<Class<?>> result = new ArrayList<>();
        result.add(AopUtils.getTargetClass(definition));
        result.addAll(List.of(AopProxyUtils.proxiedUserInterfaces(definition)));
        return result;
    }
}
