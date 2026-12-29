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
     * 已擦除泛型的待计算锁定义持有项，run 时调用 calculator 计算 key 片段。
     *
     * @param definition 锁定义实例
     * @param param      锁参数对象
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

    private NutLockTemplate() {
    }

    /**
     * 用指定的后端获取锁 SPI 创建分步构建器，acquirer 由构建器持有，run 时调用。
     *
     * @param acquirer 后端获取锁 SPI
     * @return 定义锁步骤，尚未设置属性时不可执行 run
     */
    public static DefineStep with(LockAcquirer acquirer) {
        return new Steps(acquirer);
    }

    /**
     * 定义锁步骤：至少定义一个锁后才能进入属性步骤。
     */
    public interface DefineStep {

        /**
         * 定义一个锁及其参数对象，顺序即锁获取顺序。
         *
         * @param definition 锁定义实例
         * @param param      锁参数对象，类型匹配 definition 的泛型 T
         * @param <T>        锁参数类型
         * @return 属性步骤，可继续定义锁或设置属性
         */
        <T> PropertiesStep define(LockDefinition<T> definition, T param);
    }

    /**
     * 属性步骤：可继续追加锁定义，或设置属性进入执行步骤。
     */
    public interface PropertiesStep extends DefineStep {

        /**
         * 指定本次加锁的属性（超时与过期）。
         *
         * @param properties 锁属性
         * @return 执行步骤
         */
        Builder properties(LockProperties properties);

        /**
         * 启用 fencing token，覆盖全局默认值。
         *
         * @return 执行步骤
         */
        Builder fencingEnabled();
    }

    /**
     * 执行步骤：属性已设置，可加锁执行业务逻辑。
     */
    public interface Builder {

        /**
         * 组装 LockRequest，委托后端加锁，执行无返回值的业务逻辑后自动释放锁。
         *
         * @param action 受锁保护的业务逻辑
         */
        void runWithoutResult(Runnable action);

        /**
         * 组装 LockRequest，委托后端加锁，执行有返回值的业务逻辑并返回结果，最后自动释放锁。
         *
         * @param action 受锁保护的业务逻辑
         * @param <T>    返回值类型
         * @return 业务逻辑返回值
         */
        <T> T run(Supplier<T> action);
    }

    private static final class Steps implements DefineStep, PropertiesStep, Builder {

        private final LockAcquirer acquirer;
        private final List<PendingLock> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        private Steps(LockAcquirer acquirer) {
            this.acquirer = Objects.requireNonNull(acquirer, "acquirer must not be null");
        }

        @Override
        public <T> PropertiesStep define(LockDefinition<T> definition, T param) {
            Objects.requireNonNull(definition, "definition must not be null");
            Objects.requireNonNull(param, "param must not be null");
            pendingLocks.add(new PendingLock(definition, param));
            return this;
        }

        @Override
        public Builder properties(LockProperties properties) {
            this.properties = properties;
            return this;
        }

        @Override
        public Builder fencingEnabled() {
            this.properties = new LockProperties(
                    properties.timeout(),
                    properties.expire(),
                    true
            );
            return this;
        }

        @Override
        public void runWithoutResult(Runnable action) {
            Objects.requireNonNull(action, "action must not be null");
            DistributedLock lock = acquire(buildRequest());
            try {
                action.run();
            } finally {
                releaseQuietly(lock);
            }
        }

        @Override
        public <T> T run(Supplier<T> action) {
            Objects.requireNonNull(action, "action must not be null");
            DistributedLock lock = acquire(buildRequest());
            try {
                return action.get();
            } finally {
                releaseQuietly(lock);
            }
        }

        /**
         * 输出锁的明文与压缩 key 后委托后端获取，便于加锁失败时定位。
         */
        private DistributedLock acquire(LockRequest request) {
            LOG.info("Acquiring distributed lock: {}", acquirer.describe(request));
            return acquirer.acquire(request);
        }

        /**
         * finally 路径释放锁：捕获释放异常避免覆盖业务异常；锁已过期时由 expire 兜底。
         */
        private static void releaseQuietly(DistributedLock lock) {
            try {
                lock.unlock();
            } catch (RuntimeException e) {
                LOG.warn("Failed to release distributed lock: {}", lock.identity(), e);
            }
        }

        /**
         * 组装 LockRequest：逐个调用 calculator 计算 key 片段并生成 LockIdentity 列表。
         */
        private LockRequest buildRequest() {
            List<LockIdentity> identities = pendingLocks.stream()
                    .map(PendingLock::toIdentity)
                    .collect(Collectors.toList());
            return new LockRequest(identities, properties);
        }
    }
}
