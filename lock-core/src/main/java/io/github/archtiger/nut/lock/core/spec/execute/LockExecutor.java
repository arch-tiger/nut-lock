package io.github.archtiger.nut.lock.core.spec.execute;

import io.github.archtiger.nut.lock.core.model.LockInfo;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 执行层 SPI：消费获取层产出的 {@link LockInfo}，在此时才真正加锁并返回释放凭据。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public interface LockExecutor {

    /**
     * 按信息列表加锁，成功返回释放凭据，交由释放层释放。
     *
     * @param infos 单锁信息列表（一项为单锁，多项为联锁，按声明顺序）
     * @return 释放凭据
     */
    LockHandle execute(List<LockInfo> infos);

    /**
     * 拼接所有锁的明文描述与实际 key，供异常信息与释放凭据 identity() 使用，多把锁按声明顺序以逗号分隔。
     *
     * @param infos 单锁信息列表
     * @return 逗号分隔的锁描述
     */
    default String describe(List<LockInfo> infos) {
        return infos.stream()
                .map(info -> "namespace=" + info.identity().namespace()
                        + ", parts=" + info.identity().parts() + " (" + info.key() + ")")
                .collect(Collectors.joining(","));
    }
}
