package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.execute.LockHandle;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 分布式锁模板：分步收集锁定义与参数，run 时经获取层算出单锁信息，组装后交执行层加锁，finally 交释放层释放。
 * <p>
 * 用法：
 * <pre>{@code
 * NutLockTemplate.with(formatter, executor, releaser)
 *         .define(orderCreateLock, orderLockParam)
 *         .define(stockDeductLock, stockLockParam)
 *         .properties(properties)
 *         .runWithoutResult(() -> createOrderWithStock(cmd));
 * }</pre>
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Slf4j
public final class NutLockTemplate {

    /**
     * 已擦除泛型的待计算锁定义持有项，run 时经 NutLockCalculator 计算单锁信息。
     *
     * @param definition 锁定义实例
     * @param param      锁参数对象
     */
    private record PendingLock(LockDefinition<?> definition, Object param) {

        /**
         * 擦除泛型后调用获取层计算单锁信息；泛型在编译期已绑定，unchecked 安全。
         *
         * @param formatter 锁 key 格式化器
         * @param properties 锁属性
         * @return 单锁计算信息
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        LockInfo toInfo(LockKeyFormatter formatter, LockProperties properties) {
            return NutLockCalculator.with(formatter)
                    .define((LockDefinition) definition, param)
                    .properties(properties)
                    .calculate();
        }
    }

    private NutLockTemplate() {
    }

    /**
     * 用三层组件创建分步构建器，run 时才执行获取、加锁与释放。
     *
     * @param formatter 获取层 key 格式化器
     * @param executor  执行层 SPI
     * @param releaser  释放层 SPI
     * @return 定义锁步骤，尚未设置属性时不可执行 run
     */
    public static DefineStep with(LockKeyFormatter formatter, LockExecutor executor, LockReleaser releaser) {
        return new Steps(formatter, executor, releaser);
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
    }

    /**
     * 执行步骤：属性已设置，可加锁执行业务逻辑。
     */
    public interface Builder {

        /**
         * 计算单锁信息、委托执行层加锁，执行无返回值的业务逻辑后交释放层释放。
         *
         * @param action 受锁保护的业务逻辑
         */
        void runWithoutResult(Runnable action);

        /**
         * 计算单锁信息、委托执行层加锁，执行有返回值的业务逻辑并返回结果，最后交释放层释放。
         *
         * @param action 受锁保护的业务逻辑
         * @param <T>    返回值类型
         * @return 业务逻辑返回值
         */
        <T> T run(Supplier<T> action);
    }

    private static final class Steps implements DefineStep, PropertiesStep, Builder {

        private final LockKeyFormatter formatter;
        private final LockExecutor executor;
        private final LockReleaser releaser;
        private final List<PendingLock> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        private Steps(LockKeyFormatter formatter, LockExecutor executor, LockReleaser releaser) {
            this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
            this.executor = Objects.requireNonNull(executor, "executor must not be null");
            this.releaser = Objects.requireNonNull(releaser, "releaser must not be null");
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
        public void runWithoutResult(Runnable action) {
            Objects.requireNonNull(action, "action must not be null");
            LockHandle handle = acquire(buildInfos());
            try {
                action.run();
            } finally {
                releaseQuietly(handle);
            }
        }

        @Override
        public <T> T run(Supplier<T> action) {
            Objects.requireNonNull(action, "action must not be null");
            LockHandle handle = acquire(buildInfos());
            try {
                return action.get();
            } finally {
                releaseQuietly(handle);
            }
        }

        /**
         * 输出锁的明文与 key 后委托执行层加锁，便于加锁失败时定位。
         */
        private LockHandle acquire(List<LockInfo> infos) {
            log.info("Acquiring distributed lock: {}", executor.describe(infos));
            return executor.execute(infos);
        }

        /**
         * finally 路径交释放层释放：捕获释放异常避免覆盖业务异常；锁已过期时由 expire 兜底。
         */
        private void releaseQuietly(LockHandle handle) {
            try {
                releaser.release(handle);
            } catch (RuntimeException e) {
                log.warn("Failed to release distributed lock: {}", handle.identity(), e);
            }
        }

        /**
         * 组装单锁信息列表：逐项经获取层计算，run 时才执行 calculator。
         */
        private List<LockInfo> buildInfos() {
            return pendingLocks.stream()
                    .map(pending -> pending.toInfo(formatter, properties))
                    .toList();
        }
    }
}
