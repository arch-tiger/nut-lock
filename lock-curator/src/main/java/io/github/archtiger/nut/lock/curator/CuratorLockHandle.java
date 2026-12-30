package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.spec.execute.AbstractLockHandle;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.List;

/**
 * Curator 锁释放凭据，由 CuratorLockReleaser 实现释放与持有判定。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class CuratorLockHandle extends AbstractLockHandle {

    private final InterProcessLock delegate;
    private final List<InterProcessMutex> mutexes;

    CuratorLockHandle(InterProcessLock delegate, List<InterProcessMutex> mutexes, String identity) {
        super(identity);
        this.delegate = delegate;
        this.mutexes = mutexes;
    }

    InterProcessLock delegate() {
        return delegate;
    }

    List<InterProcessMutex> mutexes() {
        return mutexes;
    }
}
