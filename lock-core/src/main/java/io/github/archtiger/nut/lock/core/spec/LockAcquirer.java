package io.github.archtiger.nut.lock.core.spec;

import io.github.archtiger.nut.lock.core.model.LockIdentity;
import io.github.archtiger.nut.lock.core.model.LockRequest;

import java.util.stream.Collectors;

/**
 * 后端获取锁 SPI：接收 lock-core 解析出的加锁请求，执行实际获取并返回已持有的锁句柄。
 * <p>
 * 实现方对 timeout/expire 中 {@code <= 0} 的时长回退到
 * {@link io.github.archtiger.nut.lock.core.constant.LockConstant} 的默认常量；
 * 负责单锁与联锁分发及加锁失败异常抛出，
 * 「获取→执行→释放」的编排由 NutLockTemplate 承担。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public interface LockAcquirer {

    /**
     * 获取一次锁，成功则返回已持有的锁实例。
     *
     * @param request 一次加锁请求（单锁 identities.size()==1，联锁 &gt;1）
     * @return 已成功获取的锁实例，调用方负责 finally 中 {@link DistributedLock#unlock()}
     */
    DistributedLock acquire(LockRequest request);

    /**
     * 将锁身份转为明文业务描述，输出 {@code namespace=<namespace>, parts=<parts>}，供日志与排障使用。
     *
     * @param identity 锁身份标识
     * @return 明文业务描述
     */
    default String toPlainText(LockIdentity identity) {
        return "namespace=" + identity.namespace() + ", parts=" + identity.parts();
    }

    /**
     * 将锁身份转为后端实际加锁使用的压缩 key，供加锁与后端定位使用。
     *
     * @param identity 锁身份标识
     * @return 压缩后的后端 key
     */
    String toCompressedKey(LockIdentity identity);

    /**
     * 拼接所有锁的明文描述与实际压缩 key，供异常信息与锁句柄 identity() 使用，多把锁按声明顺序以逗号分隔。
     * <p>
     * 例如单锁 namespace={@code order}、parts={@code ["o1", "o2"]}（Redis / 内存后端）：
     * <pre>{@code
     * namespace=order, parts=[o1, o2] (order:808945895c0f05140cf78eb2e60ace73)
     * }</pre>
     *
     * @param request 一次加锁请求
     * @return 逗号分隔的锁描述
     */
    default String describe(LockRequest request) {
        return request.identities().stream()
                .map(identity -> toPlainText(identity) + " (" + toCompressedKey(identity) + ")")
                .collect(Collectors.joining(","));
    }
}
