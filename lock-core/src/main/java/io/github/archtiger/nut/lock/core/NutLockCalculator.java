package io.github.archtiger.nut.lock.core;

import io.github.archtiger.nut.lock.core.internal.utils.LockTimeUtil;
import io.github.archtiger.nut.lock.core.model.*;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinition;
import io.github.archtiger.nut.lock.core.spec.acquire.LockDefinitionEntry;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.acquire.LockSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 锁纯计算入口：按锁定义与参数计算锁身份与后端 key，产出 {@link LockBundle} 纯数据，不创建或获取锁实现。
 * <p>
 * 用法：
 * <pre>{@code
 * LockBundle bundle = NutLockCalculator.begin()
 *         .formatter(formatter)
 *         .define(new LockDefinitionBinding<>(OrderCreateLock.class, orderLockParam))
 *         .define(new LockDefinitionBinding<>(StockDeductLock.class, stockLockParam))
 *         .properties(properties)
 *         .calculate();
 * }</pre>
 * 一项为单锁，多项为联锁；{@code formatter} 可为当前后端的 {@link LockKeyFormatter} 实现或任意自定义实现。
 * 返回的 {@link LockBundle} 为纯数据，调用方据其锁项与最终时长自行装配、获取并释放原生锁。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public final class NutLockCalculator {

    private NutLockCalculator() {
    }

    /**
     * 开始分步计算：先指定 key 格式化器，随后定义锁。
     *
     * @return 格式化器步骤
     */
    public static FormatterStep begin() {
        return new Steps();
    }

    /**
     * 格式化器步骤：指定 key 格式化器后进入定义锁步骤。
     */
    public sealed interface FormatterStep permits Steps {

        /**
         * 指定 key 格式化器，决定 LockItem.key 的生成规则。
         *
         * @param formatter key 格式化器
         * @return 定义锁步骤
         */
        DefineStep formatter(LockKeyFormatter formatter);
    }

    /**
     * 定义锁步骤：至少定义一个锁，可继续追加以声明联锁。
     */
    public sealed interface DefineStep permits PropertiesStep, Steps {

        /**
         * 定义一个锁定义绑定，顺序即锁获取顺序；实参类型由计算阶段按缓存的泛型统一校验。
         *
         * @param binding 锁定义声明类型与实参的绑定
         * @return 属性步骤，可继续定义锁或设置属性
         */
        PropertiesStep define(LockDefinitionBinding<?> binding);
    }

    /**
     * 属性步骤：可继续追加锁定义，或设置属性进入计算步骤。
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
     * 计算步骤：产出单锁或联锁的计算产物。
     */
    public sealed interface Calculator permits Steps {

        /**
         * 执行 key 片段计算并组装锁计算产物，不获取锁。
         *
         * @return 锁计算产物
         */
        LockBundle calculate();
    }

    private static final class Steps implements FormatterStep, DefineStep, PropertiesStep, Calculator {

        private LockKeyFormatter formatter;
        private final List<LockDefinitionBinding<?>> pendingLocks = new ArrayList<>();
        private LockProperties properties;

        private Steps() {
        }

        @Override
        public DefineStep formatter(LockKeyFormatter formatter) {
            this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
            return this;
        }

        @Override
        public PropertiesStep define(LockDefinitionBinding<?> binding) {
            pendingLocks.add(Objects.requireNonNull(binding, "binding must not be null"));
            return this;
        }

        @Override
        public Calculator properties(LockProperties properties) {
            this.properties = Objects.requireNonNull(properties, "properties must not be null");
            return this;
        }

        @Override
        public LockBundle calculate() {
            List<LockItem> items = pendingLocks.stream()
                    .map(this::calculateItem)
                    .toList();
            String planText = planText(items);
            return LockBundle.builder()
                    .items(items)
                    .properties(LockProperties.builder()
                            .timeout(LockTimeUtil.timeout(properties))
                            .expire(LockTimeUtil.expire(properties))
                            .build())
                    .planText(planText)
                    .build();
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private LockItem calculateItem(LockDefinitionBinding<?> binding) {
            LockDefinitionEntry entry = LockDefinition.getOrThrow(binding.definitionType());
            Class<?> expectedType = entry.parameterType();
            Object param = binding.param();
            if (!expectedType.isInstance(param)) {
                throw new IllegalArgumentException("Lock param type mismatch: expected " + expectedType.getName()
                        + " but got " + param.getClass().getName());
            }
            LockSpec spec = entry.instance().spec();
            List<String> parts = spec.partsCalculator().calculate(param);
            LockIdentity identity = LockIdentity.builder()
                    .namespace(spec.namespace())
                    .parts(parts)
                    .build();
            String key = formatter.format(identity);
            return new LockItem(key, planText(spec, identity, key));
        }

        /**
         * 按声明顺序拼接各项锁方案文本，形成整批锁方案文本。
         */
        private static String planText(List<LockItem> items) {
            return items.stream().map(LockItem::planText).collect(Collectors.joining(","));
        }

        /**
         * 拼接锁方案文本：规格名 + namespace、明文片段与后端实际 key，供异常信息与日志使用。
         */
        private static String planText(LockSpec<?> spec, LockIdentity identity, String key) {
            return spec.description() + " [namespace=" + identity.namespace()
                    + ", parts=" + identity.parts() + " (" + key + ")]";
        }
    }
}
