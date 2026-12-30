package io.github.archtiger.nut.lock.core.memory;

import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor.Lease;
import io.github.archtiger.nut.lock.core.spec.execute.AbstractLockHandle;

import java.util.List;

/**
 * 进程内锁释放凭据，由 InMemoryLockReleaser 实现释放与持有判定。
 *
 * @author LiXin
 * @since 2026/12/30
 */
final class InMemoryLockHandle extends AbstractLockHandle {

    private final InMemoryLockExecutor executor;
    private final List<Lease> held;

    InMemoryLockHandle(InMemoryLockExecutor executor, List<Lease> held, String identity) {
        super(identity);
        this.executor = executor;
        this.held = List.copyOf(held);
    }

    InMemoryLockExecutor executor() {
        return executor;
    }

    List<Lease> held() {
        return held;
    }
}
