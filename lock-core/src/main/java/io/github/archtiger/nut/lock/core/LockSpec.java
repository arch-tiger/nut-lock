package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;

/**
 * 一类业务对象的锁规格：将命名空间与锁键计算策略绑定在一起。
 *
 * @param <T>         锁键计算所依据的业务对象类型
 * @param namespace   锁命名空间，用于隔离不同业务域
 * @param calculator  从业务对象推导该命名空间下的锁键列表
 * @param description 锁规格的文字说明
 */
public record LockSpec<T>(
        String namespace,
        LockCalculator<T> calculator,
        String description
) {
    public static <T> LockSpec<T> of(String namespace, LockCalculator<T> calculator, String description) {
        StringUtil.requireNonBlank(namespace, "namespace");
        StringUtil.requireNonBlank(description, "description");
        return new LockSpec<>(namespace, calculator, description);
    }

    public static <T> Builder<T> builder() {
        return new Builder<>();
    }

    public static final class Builder<T> {
        private String namespace;
        private LockCalculator<T> calculator;
        private String description;

        private Builder() {
        }

        public Builder<T> namespace(String namespace) {
            this.namespace = namespace;
            return this;
        }

        public Builder<T> calculator(LockCalculator<T> calculator) {
            this.calculator = calculator;
            return this;
        }

        public Builder<T> description(String description) {
            this.description = description;
            return this;
        }

        public LockSpec<T> build() {
            return new LockSpec<>(namespace, calculator, description);
        }
    }
}
