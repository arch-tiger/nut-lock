package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;

/**
 * 两层组件装配载体：key 格式化器与执行层。
 *
 * @param formatter key 格式化器，决定 LockItem.key 的生成规则
 * @param executor  执行层组件
 * @author LiXin
 * @since 2026/12/30
 */
record LockLayers(LockKeyFormatter formatter, LockExecutor executor) {
}
