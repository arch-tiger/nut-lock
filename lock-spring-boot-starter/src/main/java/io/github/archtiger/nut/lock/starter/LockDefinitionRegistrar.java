package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import org.jspecify.annotations.NonNull;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

/**
 * 收集容器中所有 {@link LockDefinition} Bean 并注册到锁定义缓存，避免应用手动调用 {@link LockDefinition#register}。
 * <p>
 * 以 {@code AopUtils.getTargetClass} 取得的原始实现类（普通 Bean 为自身类，CGLIB 与 JDK 代理为目标实现类）
 * 作为缓存 key，实例直接用容器内的 Bean。该类泛型不可解析时启动失败。
 * 已手动注册过的类型由 {@link LockDefinition#register} 快路径直接复用。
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
    public void afterSingletonsInstantiated() {
        applicationContext.getBeansOfType(LockDefinition.class).values()
                .forEach(LockDefinitionRegistrar::register);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void register(LockDefinition<?> definition) {
        // 普通 Bean 为自身类，CGLIB 与 JDK 代理为目标实现类；业务按该原始类型引用锁定义。
        Class<?> type = AopUtils.getTargetClass(definition);
        LockDefinition.register((Class) type, () -> definition);
    }
}
