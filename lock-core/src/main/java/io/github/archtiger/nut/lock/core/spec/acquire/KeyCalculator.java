package io.github.archtiger.nut.lock.core.spec.acquire;

import java.util.List;

/**
 * 单把锁的 key 片段计算器，返回片段按序拼接为 key 后与 namespace 组成 LockKey。
 * <p>
 * 返回的 {@code List<String>} 是<b>单把锁</b>的 key 片段，不是多把锁；
 * 多把锁通过 {@code @NutLock} 的多个 {@code @LockItem} 声明。
 * 空列表、{@code null} 元素、空串视为配置错误，由 {@code LockIdentity} 构造器统一校验。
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
}
