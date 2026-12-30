package io.github.archtiger.nut.lock.core.spec.execute;

/**
 * LockHandle 的骨架实现：收拢各后端共享的 identity 存储。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public abstract class AbstractLockHandle implements LockHandle {

    private final String identity;

    protected AbstractLockHandle(String identity) {
        this.identity = identity;
    }

    @Override
    public String identity() {
        return identity;
    }
}
