package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.model.LockBundle;
import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 分布式锁模板：分步收集锁定义与参数，run 时经 {@link NutLockCalculator} 计算锁计算产物、交执行层组装分布式锁并加锁，finally 释放。
 * <p>
 * 用法：
 * <pre>{@code
 * NutLockTemplate.begin()
 *         .formatter(formatter)
 *         .executor(executor)
 *         .define(new LockDefinitionBinding<>(OrderCreateLock.class, orderLockParam))
 *         .define(new LockDefinitionBinding<>(StockDeductLock.class, stockLockParam))
 *         .properties(properties)
 *         .runWithoutResult(() -> createOrderWithStock(cmd));
 * }</pre>
 *
 * @author LiXin
 * @since 2026/12/28
 */
@Slf4j
public final class NutLockTemplate {

    private NutLockTemplate() {
    }

    /**
     * 开始分步构建：先指定 key 格式化器，再指定执行层组件，随后定义锁。
     *
     * @return 格式化器步骤
     */
    public static FormatterStep begin() {
        return new Steps();
    }

    /**
     * 格式化器步骤：指定 key 格式化器后进入执行层步骤。
     */
    public sealed interface FormatterStep permits Steps {

        /**
         * 指定 key 格式化器，决定 LockItem.key 的生成规则。
         *
         * @param formatter key 格式化器
         * @return 执行层步骤
         */
        ExecutorStep formatter(LockKeyFormatter formatter);
    }

    /**
     * 执行层步骤：指定执行层组件后进入定义锁步骤，至少定义一个锁才能设置属性。
     */
    public sealed interface ExecutorStep permits Steps {

        /**
         * 指定执行层组件，负责组装延迟分布式锁。
         *
         * @param executor 执行层组件
         * @return 定义锁步骤，至少定义一个锁后才能设置属性
         */
        DefineStep executor(LockExecutor executor);
    }

    /**
     * 定义锁步骤：至少定义一个锁后才能进入属性步骤。
     */
    public interface DefineStep {

        /**
         * 定义一个锁定义绑定，顺序即锁获取顺序；实参类型由计算阶段按缓存的泛型统一校验。
         *
         * @param binding 锁定义声明类型与实参的绑定
         * @return 属性步骤，可继续定义锁或设置属性
         */
        PropertiesStep define(LockDefinitionBinding<?> binding);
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
         * 编排锁计算产物、加锁，执行无返回值的业务逻辑后释放锁。
         *
         * @param action 受锁保护的业务逻辑
         */
        void runWithoutResult(Runnable action);

        /**
         * 编排锁计算产物、加锁，执行有返回值的业务逻辑并返回结果，最后释放锁。
         *
         * @param action 受锁保护的业务逻辑
         * @param <T>    返回值类型
         * @return 业务逻辑返回值
         */
        <T> T run(Supplier<T> action);
    }

    private static final class Steps implements FormatterStep, ExecutorStep, DefineStep, PropertiesStep, Builder {

        private LockKeyFormatter formatter;
        private LockExecutor executor;
        private final List<LockDefinitionBinding<?>> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        private Steps() {
        }

        @Override
        public ExecutorStep formatter(LockKeyFormatter formatter) {
            this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
            return this;
        }

        @Override
        public DefineStep executor(LockExecutor executor) {
            this.executor = Objects.requireNonNull(executor, "executor must not be null");
            return this;
        }

        @Override
        public PropertiesStep define(LockDefinitionBinding<?> binding) {
            pendingLocks.add(Objects.requireNonNull(binding, "binding must not be null"));
            return this;
        }

        @Override
        public Builder properties(LockProperties properties) {
            this.properties = Objects.requireNonNull(properties, "properties must not be null");
            return this;
        }

        @Override
        public void runWithoutResult(Runnable action) {
            Objects.requireNonNull(action, "action must not be null");
            DistributedLock lock = prepare();
            lock(lock);
            try {
                action.run();
            } finally {
                releaseQuietly(lock);
            }
        }

        @Override
        public <T> T run(Supplier<T> action) {
            Objects.requireNonNull(action, "action must not be null");
            DistributedLock lock = prepare();
            lock(lock);
            try {
                return action.get();
            } finally {
                releaseQuietly(lock);
            }
        }

        /**
         * 经计算器产出锁计算产物后组装延迟加锁的 DistributedLock，此时不触达后端。
         */
        private DistributedLock prepare() {
            NutLockCalculator.DefineStep defineStep = NutLockCalculator.begin().formatter(formatter);
            for (LockDefinitionBinding<?> binding : pendingLocks) {
                defineStep = defineStep.define(binding);
            }
            LockBundle bundle = ((NutLockCalculator.PropertiesStep) defineStep).properties(properties).calculate();
            return executor.execute(bundle);
        }

        /**
         * 执行阶段真正加锁，输出描述便于加锁失败时定位。
         */
        private void lock(DistributedLock lock) {
            log.info("Acquiring distributed lock: {}", lock.description());
            lock.lock();
        }

        /**
         * finally 路径释放锁：捕获释放异常避免覆盖业务异常；锁已过期时由 expire 兜底。
         */
        private void releaseQuietly(DistributedLock lock) {
            try {
                lock.unlock();
            } catch (RuntimeException e) {
                log.warn("Failed to release distributed lock: {}", lock.description(), e);
            }
        }
    }
}
