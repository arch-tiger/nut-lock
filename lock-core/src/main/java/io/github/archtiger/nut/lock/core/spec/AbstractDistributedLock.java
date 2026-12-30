package io.github.archtiger.nut.lock.core.spec;

/**
 * {@link DistributedLock} 的骨架实现：收拢各后端共享的锁描述存储。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public abstract class AbstractDistributedLock implements DistributedLock {

    private final String description;

    protected AbstractDistributedLock(String description) {
        this.description = description;
    }

    @Override
    public String description() {
        return description;
    }
}
