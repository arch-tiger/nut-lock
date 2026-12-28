package io.github.archtiger.nut.lock.core.spec;

import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;

import java.util.List;
import java.util.Objects;

/**
 * 单把锁的 key 片段计算器，返回片段按序拼接为 key 后与 namespace 组成 LockKey。
 * <p>
 * 返回的 {@code List<String>} 是<b>单把锁</b>的 key 片段，不是多把锁；
 * 多把锁通过 {@code @NutLock} 的多个 {@code @NutLock.Item} 声明。
 * 空列表、{@code null} 元素、空串视为配置错误。
 *
 * @param <T> 锁键计算所依据的业务对象类型
 * @author LiXin
 * @since 2026/12/28
 */
@FunctionalInterface
public interface KeyCalculator<T> {
    /**
     * 根据锁参数计算单把锁的 key 片段列表。
     *
     * @param param 锁参数对象
     * @return 按序参与拼接的 key 片段列表
     */
    List<String> calculate(T param);

    /**
     * 将若干锁键片段封装为不可变列表，供锁键计算器返回；
     * 参数为 null、空数组，或含 null、空串片段时抛异常。
     *
     * @param parts 锁键片段，按顺序参与拼接，不能为 null、空数组或含 null、空串元素
     * @return 不可变的锁键片段列表
     */
    static List<String> keys(String... parts) {
        Objects.requireNonNull(parts, "parts must not be null");
        if (parts.length == 0) {
            throw new IllegalArgumentException("parts must not be empty");
        }
        for (int i = 0; i < parts.length; i++) {
            StringUtil.requireNonEmpty(parts[i], "parts[" + i + "] must not be null or empty");
        }
        return List.of(parts);
    }
}
