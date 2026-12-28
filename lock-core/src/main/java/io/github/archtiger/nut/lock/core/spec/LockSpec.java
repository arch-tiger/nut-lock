package io.github.archtiger.nut.lock.core.spec;

import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;

import java.util.Objects;

/**
 * 一类业务对象的锁规格：将命名空间与锁键计算策略绑定在一起。
 * <p>
 * 使用示例：
 * <pre>{@code
 * LockSpec<OrderLockParam> spec = LockSpec.<OrderLockParam>builder()
 *         .description("创建订单")
 *         .namespace("order")
 *         .calculator(p -> KeyCalculator.keys(p.user().tenantId(), p.order().orderId()));
 * }</pre>
 *
 * @param <T>         锁键计算所依据的业务对象类型
 * @param description 锁规格的文字说明
 * @param namespace   锁命名空间，用于隔离不同业务域
 * @param calculator  从业务对象推导该命名空间下的锁键片段列表
 * @author LiXin
 * @since 2026/12/28
 */
public record LockSpec<T>(
        String description,
        String namespace,
        KeyCalculator<T> calculator
) {
    public LockSpec {
        StringUtil.requireNonBlank(description, "description must not be blank");
        StringUtil.requireNonBlank(namespace, "namespace must not be blank");
        Objects.requireNonNull(calculator, "calculator must not be null");
    }

    public static <T> DescriptionStep<T> builder() {
        return new Builder<>();
    }

    public interface DescriptionStep<T> {
        NamespaceStep<T> description(String description);
    }

    public interface NamespaceStep<T> {
        CalculatorStep<T> namespace(String namespace);
    }

    public interface CalculatorStep<T> {
        LockSpec<T> calculator(KeyCalculator<T> calculator);
    }

    private static final class Builder<T>
            implements DescriptionStep<T>, NamespaceStep<T>, CalculatorStep<T> {
        private String description;
        private String namespace;

        private Builder() {
        }

        @Override
        public NamespaceStep<T> description(String description) {
            this.description = description;
            return this;
        }

        @Override
        public CalculatorStep<T> namespace(String namespace) {
            this.namespace = namespace;
            return this;
        }

        @Override
        public LockSpec<T> calculator(KeyCalculator<T> calculator) {
            return new LockSpec<>(description, namespace, calculator);
        }
    }
}
