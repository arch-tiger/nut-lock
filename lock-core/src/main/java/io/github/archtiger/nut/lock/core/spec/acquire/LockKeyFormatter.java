package io.github.archtiger.nut.lock.core.spec.acquire;

import io.github.archtiger.nut.lock.core.model.LockIdentity;

/**
 * 锁 key 格式化器：将锁身份转为后端实际加锁使用的 key，供获取层定制 key 格式。
 * 实现层默认以 {@code LockConstant.KEY_PREFIX} 作为 key 前缀，可经构造参数指定其他前缀。
 *
 * @author LiXin
 * @since 2026/12/30
 */
@FunctionalInterface
public interface LockKeyFormatter {

    /**
     * 按锁身份生成实际加锁使用的 key。
     *
     * @param identity 锁身份标识
     * @return 实际加锁 key（含全局前缀）
     */
    String format(LockIdentity identity);
}
