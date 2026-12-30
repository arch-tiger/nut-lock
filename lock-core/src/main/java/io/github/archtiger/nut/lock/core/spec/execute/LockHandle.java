package io.github.archtiger.nut.lock.core.spec.execute;

/**
 * 执行层产出的释放凭据：不透明，交由释放层释放与判定持有状态。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface LockHandle {

    /**
     * 返回锁的明文与压缩 key 描述，供日志与排障使用。
     *
     * @return 锁描述
     */
    String identity();
}
