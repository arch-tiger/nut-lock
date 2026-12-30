package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.model.LockDefinitionBinding;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 分布式锁模板：分步收集锁定义与参数，run 时经 {@link NutLockCalculator} 逐项计算锁信息、交执行层组装分布式锁并加锁，finally 释放。
 * <p>
 * 用法：
 * <pre>{@code
 * NutLockTemplate.with(formatter, executor)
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

    private NutLockTemplate() {
    }

    /**
     * 用 key 格式化器与执行层组件创建分步构建器，run 时才计算、加锁与释放。
     *
     * @param formatter key 格式化器，决定 LockInfo.key 的生成规则
     * @param executor  执行层组件
     * @return 定义锁步骤，尚未设置属性时不可执行 run
     */
    public static DefineStep with(LockKeyFormatter formatter, LockExecutor executor) {
        return new Steps(formatter, executor);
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
         * 编排锁信息、加锁，执行无返回值的业务逻辑后释放锁。
         *
         * @param action 受锁保护的业务逻辑
         */
        void runWithoutResult(Runnable action);

        /**
         * 编排锁信息、加锁，执行有返回值的业务逻辑并返回结果，最后释放锁。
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
        private final List<LockDefinitionBinding> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        private Steps(LockKeyFormatter formatter, LockExecutor executor) {
            this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
            this.executor = Objects.requireNonNull(executor, "executor must not be null");
        }

        @Override
        public <T> PropertiesStep define(LockDefinition<T> definition, T param) {
            Objects.requireNonNull(definition, "definition must not be null");
            Objects.requireNonNull(param, "param must not be null");
            pendingLocks.add(LockDefinitionBinding.builder()
                    .definition(definition)
                    .param(param)
                    .build());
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
            DistributedLock lock = acquire();
            try {
                action.run();
            } finally {
                releaseQuietly(lock);
            }
        }

        @Override
        public <T> T run(Supplier<T> action) {
            Objects.requireNonNull(action, "action must not be null");
            DistributedLock lock = acquire();
            try {
                return action.get();
            } finally {
                releaseQuietly(lock);
            }
        }

        /**
         * 逐项计算锁信息后加锁，输出描述便于加锁失败时定位。
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private DistributedLock acquire() {
            List<LockInfo> infos = pendingLocks.stream()
                    .map(binding -> NutLockCalculator.with(formatter)
                            .define((LockDefinition) binding.definition(), binding.param())
                            .properties(properties)
                            .calculate())
                    .toList();
            String description = infos.stream().map(LockInfo::description).collect(Collectors.joining(","));
            log.info("Acquiring distributed lock: {}", description);
            DistributedLock lock = executor.execute(infos);
            lock.lock();
            return lock;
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
