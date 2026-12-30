package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.jspecify.annotations.NonNull;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.Map;

/**
 * 收集容器中所有 {@link LockDefinition} Bean 并注册到锁定义缓存，避免应用手动调用 {@link LockDefinition#register}。
 * <p>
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
            // 解 CGLIB/JDK 代理，取用户声明的真实锁定义类型作为缓存 key，避免注解引用的类型与代理类型对不上
            Class type = AopUtils.getTargetClass(definition);
            LockDefinition.register(type, () -> definition);
        }
    }
}
