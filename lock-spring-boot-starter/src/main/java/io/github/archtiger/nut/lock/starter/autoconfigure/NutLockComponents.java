package io.github.archtiger.nut.lock.starter.autoconfigure;

import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;

/**
 * 当前后端组件载体：key 格式化器与执行层，注册为公开 Bean 供业务侧注入，
 * 取出 formatter 后可直接传给 {@link io.github.archtiger.nut.lock.core.NutLockCalculator} 做纯计算。
 *
 * @param formatter key 格式化器，决定 LockItem.key 的生成规则
 * @param executor  执行层组件
 * @author LiXin
 * @since 2026/12/30
 */
public record NutLockComponents(LockKeyFormatter formatter, LockExecutor executor) {
}
