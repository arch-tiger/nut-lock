package io.github.archtiger.nut.lock.starter;

import io.github.archtiger.nut.lock.core.spec.execute.LockExecutor;
import io.github.archtiger.nut.lock.core.spec.acquire.LockKeyFormatter;
import io.github.archtiger.nut.lock.core.spec.release.LockReleaser;

/**
 * 三层组件装配载体：获取层 key 格式化器、执行层与释放层。
 *
 * @param formatter 获取层 key 格式化器
 * @param executor  执行层 SPI
 * @param releaser  释放层 SPI
 * @author LiXin
 * @since 2026/12/30
 */
record LockLayers(LockKeyFormatter formatter, LockExecutor executor, LockReleaser releaser) {
}
