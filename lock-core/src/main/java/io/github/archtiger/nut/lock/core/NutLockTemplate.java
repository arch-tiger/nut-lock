package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import io.github.archtiger.nut.lock.core.spec.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.LockSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 分布式锁模板：以分步 builder 收集锁定义与参数，组装 LockRequest 后委托后端加锁并执行业务逻辑。
 * <p>
 * 用法：
 * <pre>{@code
 * NutLockTemplate.with(lockAcquirer)
 *         .define(orderCreateLock, orderLockParam)
 *         .define(stockDeductLock, stockLockParam)
 *         .properties(properties)
 *         .runWithoutResult(() -> createOrderWithStock(cmd));
 * }</pre>
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class NutLockTemplate {

    private static final Logger LOG = LoggerFactory.getLogger(NutLockTemplate.class);

    /**
     * 私有构造器：本类为静态入口工具，不可实例化。
     */
    private NutLockTemplate() {
    }

    /**
     * 用指定的后端获取锁 SPI 创建分步构建器，acquirer 由构建器持有，run 时调用。
     *
     * @param acquirer 后端获取锁 SPI
     * @return 构建器
     */
    public static Builder with(LockAcquirer acquirer) {
        return new Builder(acquirer);
    }

    /**
     * 分步构建器：依次添加锁定义、指定属性、绑定业务逻辑并执行。
     */
    public static final class Builder {

        private final LockAcquirer acquirer;
        private final List<PendingLock> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        /**
         * 私有构造器：由 {@link #with(LockAcquirer)} 调用，校验 acquirer 非空。
         *
         * @param acquirer 后端获取锁 SPI
         */
        private Builder(LockAcquirer acquirer) {
            this.acquirer = Objects.requireNonNull(acquirer, "acquirer must not be null");
        }

        /**
         * 定义一个锁及其参数对象，顺序即锁获取顺序。
         *
         * @param definition 锁定义实例
         * @param param      锁参数对象，类型匹配 definition 的泛型 T
         * @param <T>        锁参数类型
         * @return 构建器自身
         */
        public <T> Builder define(LockDefinition<T> definition, T param) {
            Objects.requireNonNull(definition, "definition must not be null");
            Objects.requireNonNull(param, "param must not be null");
            pendingLocks.add(new PendingLock(definition, param));
            return this;
        }

        /**
         * 指定本次加锁的属性（超时与过期）。
         *
         * @param properties 锁属性
         * @return 构建器自身
         */
        public Builder properties(LockProperties properties) {
            this.properties = Objects.requireNonNull(properties, "properties must not be null");
            return this;
        }

        /**
         * 组装 LockRequest，委托后端加锁，执行无返回值的业务逻辑后自动释放锁。
         *
         * @param action 受锁保护的业务逻辑
         */
        public void runWithoutResult(Runnable action) {
            Objects.requireNonNull(action, "action must not be null");
            try (DistributedLock lock = acquire(buildRequest())) {
                action.run();
            }
        }

        /**
         * 组装 LockRequest，委托后端加锁，执行有返回值的业务逻辑并返回结果，最后自动释放锁。
         *
         * @param action 受锁保护的业务逻辑
         * @param <T>    返回值类型
         * @return 业务逻辑返回值
         */
        public <T> T run(Supplier<T> action) {
            Objects.requireNonNull(action, "action must not be null");
            try (DistributedLock lock = acquire(buildRequest())) {
                return action.get();
            }
        }

        /**
         * 输出锁的明文与压缩 key 后委托后端获取，便于加锁失败时定位。
         *
         * @param request 一次加锁请求
         * @return 已获取的锁实例
         */
        private DistributedLock acquire(LockRequest request) {
            LOG.info("Acquiring distributed lock: {}", acquirer.describe(request));
            return acquirer.acquire(request);
        }

        /**
         * 组装 LockRequest：前置校验锁定义与属性非空，逐个调用 calculator 计算 key 片段并生成 LockIdentity 列表。
         *
         * @return 已组装的加锁请求
         */
        private LockRequest buildRequest() {
            if (pendingLocks.isEmpty()) {
                throw new IllegalStateException("At least one lock definition is required");
            }
            if (properties == null) {
                throw new IllegalStateException("LockProperties is required");
            }
            List<LockIdentity> identities = pendingLocks.stream()
                    .map(PendingLock::toIdentity)
                    .collect(Collectors.toList());
            return new LockRequest(identities, properties);
        }
    }

    /**
     * 已擦除泛型的待计算锁定义持有项，run 时调用 calculator 计算 key 片段。
     */
    private record PendingLock(LockDefinition<?> definition, Object param) {

        /**
         * 擦除泛型后调用 KeyCalculator 计算 key 片段，生成 LockIdentity；泛型在编译期已绑定，unchecked 安全。
         *
         * @return 含 namespace 与原始 key 片段的锁身份标识
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        LockIdentity toIdentity() {
            LockSpec spec = definition.spec();
            List<String> parts = spec.calculator().calculate(param);
            return new LockIdentity(spec.namespace(), parts);
        }
    }
}
