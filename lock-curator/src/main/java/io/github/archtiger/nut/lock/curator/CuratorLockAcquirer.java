package io.github.archtiger.nut.lock.curator;

import io.github.archtiger.nut.lock.core.constant.LockConstant;
import io.github.archtiger.nut.lock.core.internal.utils.StringUtil;
import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockRequest;
import io.github.archtiger.nut.lock.core.spec.DistributedLock;
import io.github.archtiger.nut.lock.core.spec.LockAcquirer;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessLock;
import org.apache.curator.framework.recipes.locks.InterProcessMultiLock;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Curator 的 LockAcquirer 实现：单锁用 InterProcessMutex，联锁用 InterProcessMultiLock。
 * <p>
 * ZooKeeper 临时顺序节点随客户端会话失效自动释放，故 expire 不参与加锁；
 * timeout 作为 acquire 的等待时间，超时未获取抛异常。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public class CuratorLockAcquirer implements LockAcquirer {

    private final CuratorFramework client;

    public CuratorLockAcquirer(CuratorFramework client) {
        this.client = client;
    }

    @Override
    public DistributedLock acquire(LockRequest request) {
        List<InterProcessMutex> mutexes = new ArrayList<>();
        List<InterProcessLock> locks = new ArrayList<>();
        for (LockIdentity identity : request.identities()) {
            InterProcessMutex mutex = new InterProcessMutex(client, toCompressedKey(identity));
            mutexes.add(mutex);
            locks.add(mutex);
        }
        InterProcessLock lock = locks.size() == 1 ? locks.get(0) : new InterProcessMultiLock(locks);
        String identity = describe(request);

        long timeout = request.properties().timeout().toMillis();
        if (timeout <= 0) {
            timeout = LockConstant.DEFAULT_TIMEOUT;
        }
        boolean acquired;
        try {
            acquired = lock.acquire(timeout, LockConstant.TIME_UNIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock acquire interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("Lock acquire failed: " + identity, e);
        }
        if (!acquired) {
            throw new IllegalStateException("Lock acquire timed out: " + identity);
        }
        return new CuratorDistributedLock(lock, List.copyOf(mutexes), identity);
    }

    /**
     * LockIdentity 转压缩 ZooKeeper 锁路径：namespace 保持明文便于按业务域排查，parts 拼接后经 XXH3-128 压缩为定长节点名。
     */
    @Override
    public String toCompressedKey(LockIdentity identity) {
        return "/" + identity.namespace() + "/" + StringUtil.compress(String.join(":", identity.parts()));
    }

    /**
     * 拼接 namespace 与原始 key 片段，输出明文业务描述，供日志排障。
     */
    @Override
    public String toPlainText(LockIdentity identity) {
        return identity.namespace() + ":" + String.join(":", identity.parts());
    }
}
