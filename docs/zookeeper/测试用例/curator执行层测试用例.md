# Curator 执行层测试用例

## 一、测试对象与范围

`CuratorLockExecutor` 与 `CuratorDistributedLock`：外部 `InterProcessLockRegistry` 注入、单锁与联锁组装、持有状态判定、当前线程持有判定、重入计数、释放失败保留状态、逆序释放与异常映射；`CuratorMutexRegistry` 的路径复用、访问序刷新与容量淘汰。

## 二、用例清单

| 编号 | 场景 | 前置条件 / 输入 | 预期结果 | 对应测试方法 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 注入注册表按路径取锁 | 自定义 `InterProcessLockRegistry` 记录调用路径，单锁 `LockBundle` | `execute` 时按 `LockItem.key` 取锁，未调用 `lock()` 时不触达获取 | obtainsLockByPathFromInjectedRegistryLazily |
| 2 | 同路径复用实例 | `CuratorMutexRegistry` 对同路径连续取锁两次 | 返回同一 `InterProcessMutex` 实例 | reusesLockInstanceForSamePathInCustomRegistry |
| 3 | 超容淘汰最旧条目 | 容量 2，依次取 `/a`、`/b`、`/c` | 再次取 `/a` 得到新实例 | evictsOldestEntryWhenCapacityExceeded |
| 4 | 命中后移至表尾 | 容量 2，取 `/a`、`/b` 后再取 `/a`，最后取 `/c` | 再次取 `/b` 得到新实例 | evictsLeastRecentlyUsedEntryAfterHit |
| 5 | 被持有的最旧条目超容时保留，释放后再淘汰 | 容量 2，取 `/held` 并标记持有、取 `/second`、`/third`；释放 `/held` 后依次取 `/fourth`、`/third`、`/fifth` | 持有中再次取 `/held` 复用同一实例；释放后经访问序成为 eldest 再超容时淘汰 | heldOldestEntrySurvivesEvictionUntilReleased |
| 6 | 单锁获取与释放 | 注入成功的 `InterProcessLock` 替身 | `lock` 后 `isHeldByCurrentThread()` 为真，`unlock` 后为假并调用底层 `release` | tracksHeldStateAcrossAcquireAndRelease |
| 7 | 联锁顺序获取与逆序释放 | 两项 `LockBundle`，注入成功替身按序记录调用 | 按 `items` 顺序获取、逆序释放 | acquiresInOrderAndReleasesInReverse |
| 8 | 联锁获取超时 | 第二把锁 `acquire` 返回 `false` | 抛 `IllegalStateException` 提示 `Lock acquire timed out`，已获取的第一把被回滚 | rollsBackAcquiredLocksAndThrowsOnTimeout |
| 9 | 获取中断 | `acquire` 抛 `InterruptedException` | 恢复中断标志并抛 `Lock acquire interrupted` | restoresInterruptFlagAndThrowsOnInterruptedAcquire |
| 10 | 未加锁直接释放 | 未调用 `lock()` 直接 `unlock()` | 抛 `IllegalMonitorStateException` 提示 `Lock is not held by current thread` | throwsIllegalMonitorStateWhenUnlockingUnheldLock |
| 11 | 非持有线程判定为未持有 | 主线程 `lock` 后由另一线程调用 `isHeldByCurrentThread()` | 返回 `false` | reportsNotHeldForNonOwnerThread |
| 12 | 非持有线程释放 | 主线程 `lock` 后由另一线程调用 `unlock()` | 抛 `IllegalMonitorStateException`，消息 `Lock is not held by current thread: <description>`，底层未 release | throwsIllegalMonitorStateWhenNonOwnerUnlocks |
| 13 | 同线程重入加锁 | 同线程对同一对象连续两次 `lock` 后依次 `unlock` | 首次 `unlock` 后仍持有且未 release，末次 `unlock` 只 release 一次并清除持有 | countsReentrantLockAndReleasesOnceOnFinalUnlock |
| 14 | 释放失败保留持有状态 | 替身首次 `release` 抛异常，再次 `unlock` 正常 | 首次抛 `IllegalStateException` 消息 `Lock release failed: <description>` 且仍持有，重试后释放成功 | retainsHeldStateWhenReleaseFails |

## 三、测试边界

- 注入的 `InterProcessLockRegistry` 与 `InterProcessLock` 替身为手工实现的进程内测试双胞胎，不连 ZooKeeper，不 mock 被测类内部协作对象；`CuratorMutexRegistry` 以包内可见容量构造器与可切换持有状态的 `InterProcessMutex` 子类替身验证复用、访问序与容量淘汰；跨线程持有判定用例以真实新线程驱动，不模拟线程。
- 断言统一 AssertJ `assertThat` / `assertThatThrownBy`，每个方法一个行为点。
- 执行方式：`mvn test`。
