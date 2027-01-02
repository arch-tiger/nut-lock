package io.github.archtiger.nut.lock.core.spec.acquire;

import io.github.archtiger.nut.lock.core.constant.LockConstant;

/**
 * 锁 key 格式化器骨架：持有不可变的 key 前缀，供子类拼接实际 key。
 *
 * @author LiXin
 * @since 2027/01/02
 */
public abstract class AbstractLockKeyFormatter implements LockKeyFormatter {

    private final String keyPrefix;

    /**
     * @param keyPrefix key 前缀，{@code null} 或空白时回退 {@link LockConstant#KEY_PREFIX}
     */
    protected AbstractLockKeyFormatter(String keyPrefix) {
        this.keyPrefix = keyPrefix == null || keyPrefix.isBlank() ? LockConstant.KEY_PREFIX : keyPrefix;
    }

    /**
     * 返回参与 key 拼接的前缀。
     *
     * @return 不可变 key 前缀
     */
    protected final String keyPrefix() {
        return keyPrefix;
    }
}
