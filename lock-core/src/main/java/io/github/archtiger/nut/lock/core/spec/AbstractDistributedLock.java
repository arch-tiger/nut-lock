package io.github.archtiger.nut.lock.core.spec;

/**
 * DistributedLock 的骨架实现：收拢各后端共享的 identity 存储，
 * 后端特有释放与持有判定仍由子类实现。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public abstract class AbstractDistributedLock implements DistributedLock {

    private final String identity;

    protected AbstractDistributedLock(String identity) {
        this.identity = identity;
    }

    @Override
    public String identity() {
        return identity;
    }
}
