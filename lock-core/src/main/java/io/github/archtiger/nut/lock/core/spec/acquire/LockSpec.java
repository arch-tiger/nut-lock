package io.github.archtiger.nut.lock.core.spec.acquire;

import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;

import java.util.Objects;

/**
 * 一类业务对象的锁规格：将命名空间与锁键片段计算策略绑定在一起。
 * <p>
 * 使用示例：
 * <pre>{@code
 * LockSpec<OrderLockParam> spec = LockSpec.<OrderLockParam>builder()
 *         .description("创建订单")
 *         .namespace("order")
 *         .partsCalculator(p -> List.of(p.user().tenantId(), p.order().orderId()))
 *         .build();
 * }</pre>
 *
 * @param <T>              锁键计算所依据的业务对象类型
 * @param description      锁规格的文字说明
 * @param namespace        锁命名空间，用于隔离不同业务域
 * @param partsCalculator  从业务对象推导该命名空间下的锁键片段列表
 * @author LiXin
 * @since 2026/12/28
 */
public record LockSpec<T>(
        String description,
        String namespace,
        KeyPartsCalculator<T> partsCalculator
) {
    public LockSpec {
        StringUtil.requireNonBlank(description, "description must not be blank");
        StringUtil.requireNamespace(namespace);
        Objects.requireNonNull(partsCalculator, "partsCalculator must not be null");
    }

    public static <T> DescriptionStep<T> builder() {
        return new Builder<>();
    }

    public interface DescriptionStep<T> {
        NamespaceStep<T> description(String description);
    }

    public interface NamespaceStep<T> {
        PartsCalculatorStep<T> namespace(String namespace);
    }

    public interface PartsCalculatorStep<T> {
        BuildStep<T> partsCalculator(KeyPartsCalculator<T> partsCalculator);
    }

    public interface BuildStep<T> {
        LockSpec<T> build();
    }

    private static final class Builder<T>
            implements DescriptionStep<T>, NamespaceStep<T>, PartsCalculatorStep<T>, BuildStep<T> {
        private String description;
        private String namespace;
        private KeyPartsCalculator<T> partsCalculator;

        private Builder() {
        }

        @Override
        public NamespaceStep<T> description(String description) {
            this.description = description;
            return this;
        }

        @Override
        public PartsCalculatorStep<T> namespace(String namespace) {
            this.namespace = namespace;
            return this;
        }

        @Override
        public BuildStep<T> partsCalculator(KeyPartsCalculator<T> partsCalculator) {
            this.partsCalculator = partsCalculator;
            return this;
        }

        @Override
        public LockSpec<T> build() {
            return new LockSpec<>(description, namespace, partsCalculator);
        }
    }
}
