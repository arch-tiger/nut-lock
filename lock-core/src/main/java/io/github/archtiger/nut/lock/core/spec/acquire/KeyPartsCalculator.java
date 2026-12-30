package io.github.archtiger.nut.lock.core.spec.acquire;

import java.util.List;

/**
 * 单把锁的 key 片段计算器：按锁参数推导参与拼接的原始片段，不产出最终加锁 key。
 * <p>
 * 返回的 {@code List<String>} 是<b>单把锁</b>的 key 片段，不是多把锁，也不是后端实际 key；
 * 多把锁通过 {@code @NutLock} 的多个 {@code @LockItem} 声明。
 * 片段由 {@code LockIdentity} 构造器统一校验并压缩，最终 key 由 {@code LockKeyFormatter} 生成。
 *
 * @param <T> 锁键计算所依据的业务对象类型
 * @author LiXin
 * @since 2026/12/28
 */
@FunctionalInterface
public interface KeyPartsCalculator<T> {

    /**
     * 根据锁参数计算单把锁的 key 片段列表。
     *
     * @param param 锁参数对象
     * @return 按序参与拼接的 key 片段列表
     */
    List<String> calculate(T param);
}
