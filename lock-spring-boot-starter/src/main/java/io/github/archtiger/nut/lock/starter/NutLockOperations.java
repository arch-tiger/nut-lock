package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.NutLockTemplate;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;

import java.util.Objects;

/**
 * 编程式加锁的 Spring Bean 形态：容器注入已绑定后端 LockAcquirer 的入口，业务侧无需自行注入 SPI 层对象。
 * <p>
 * 与 {@link NutLockTemplate#with} 的区别仅在于 acquirer 由构造时绑定，调用方从 define 开始链式编排。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public class NutLockOperations {

    private final LockAcquirer acquirer;

    public NutLockOperations(LockAcquirer acquirer) {
        this.acquirer = Objects.requireNonNull(acquirer, "acquirer must not be null");
    }

    /**
     * 定义一个锁及其参数对象，顺序即锁获取顺序。
     *
     * @param definition 锁定义实例
     * @param param      锁参数对象，类型匹配 definition 的泛型 T
     * @param <T>        锁参数类型
     * @return 属性步骤，可继续定义锁或设置属性
     */
    public <T> NutLockTemplate.PropertiesStep define(LockDefinition<T> definition, T param) {
        return NutLockTemplate.with(acquirer).define(definition, param);
    }
}
