package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockInfo;
import io.github.archtiger.nut.lock.core.model.LockProperties;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;

import java.util.List;
import java.util.Objects;

/**
 * 单锁纯计算入口：按锁定义与参数计算锁身份与后端 key，产出 {@link LockInfo} 纯数据，不创建或获取锁实现。
 * <p>
 * 用法：
 * <pre>{@code
 * LockInfo info = NutLockCalculator.with(formatter)
 *         .define(orderCreateLock, orderLockParam)
 *         .properties(properties)
 *         .calculate();
 * }</pre>
 * {@code formatter} 可为当前后端的 {@link LockKeyFormatter} 实现或任意自定义实现。返回的 {@link LockInfo} 为纯数据，调用方据其 key 与最终时长自行装配、获取并释放原生锁。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public final class NutLockCalculator {

    private NutLockCalculator() {
    }

    /**
     * 用指定的 key 格式化器创建分步构建器，格式化器可定制 LockInfo.key 的生成规则。
     *
     * @param formatter 锁 key 格式化器
     * @return 定义锁步骤
     */
    public static DefineStep with(LockKeyFormatter formatter) {
        return new Steps(formatter);
    }

    /**
     * 定义单把锁步骤：只允许定义一个锁，联锁由调用方自行组合多个 {@link LockInfo}。
     */
    public sealed interface DefineStep permits PropertiesStep, Steps {

        /**
         * 定义一个锁及其参数对象。
         *
         * @param definition 锁定义实例
         * @param param      锁参数对象，类型匹配 definition 的泛型 T
         * @param <T>        锁参数类型
         * @return 属性步骤
         */
        <T> PropertiesStep define(LockDefinition<T> definition, T param);
    }

    /**
     * 属性步骤：设置属性后方可计算结果。
     */
    public sealed interface PropertiesStep extends DefineStep permits Steps {

        /**
         * 指定本次锁属性。
         *
         * @param properties 锁属性
         * @return 计算步骤
         */
        Calculator properties(LockProperties properties);
    }

    /**
     * 计算步骤：产出单锁信息纯数据。
     */
    public sealed interface Calculator permits Steps {

        /**
         * 执行 key 片段计算并组装单锁信息，不获取锁。
         *
         * @return 单锁计算信息
         */
        LockInfo calculate();
    }

    private static final class Steps implements DefineStep, PropertiesStep, Calculator {

        private final LockKeyFormatter formatter;
        private LockDefinition<?> definition;
        private Object param;
        private LockProperties properties;

        private Steps(LockKeyFormatter formatter) {
            this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
        }

        @Override
        public <T> PropertiesStep define(LockDefinition<T> definition, T param) {
            Objects.requireNonNull(definition, "definition must not be null");
            Objects.requireNonNull(param, "param must not be null");
            this.definition = definition;
            this.param = param;
            return this;
        }

        @Override
        public Calculator properties(LockProperties properties) {
            this.properties = Objects.requireNonNull(properties, "properties must not be null");
            return this;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public LockInfo calculate() {
            LockSpec spec = definition.spec();
            List<String> parts = spec.partsCalculator().calculate(param);
            LockIdentity identity = LockIdentity.builder()
                    .namespace(spec.namespace())
                    .parts(parts)
                    .build();
            String key = formatter.format(identity);
            return LockInfo.builder()
                    .identity(identity)
                    .key(key)
                    .properties(LockProperties.builder()
                            .timeout(LockTimeUtil.timeout(properties))
                            .expire(LockTimeUtil.expire(properties))
                            .build())
                    .description(description(spec, identity, key))
                    .build();
        }

        /**
         * 拼接锁诊断描述：规格名 + namespace、明文片段与后端实际 key，供异常信息与日志使用。
         */
        private String description(LockSpec<?> spec, LockIdentity identity, String key) {
            return spec.description() + " [namespace=" + identity.namespace()
                    + ", parts=" + identity.parts() + " (" + key + ")]";
        }
    }
}
