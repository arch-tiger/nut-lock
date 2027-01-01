# Curator 执行层测试用例

## 一、测试对象与范围

`CuratorLockExecutor` 与 `CuratorDistributedLock`：外部 `InterProcessLockRegistry` 注入、单锁与联锁组装、持有状态判定、逆序释放与异常映射；`CuratorMutexRegistry` 的路径复用。

## 二、用例清单

| 编号 | 场景 | 前置条件 / 输入 | 预期结果 | 对应测试方法 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 注入注册表按路径取锁 | 自定义 `InterProcessLockRegistry` 记录调用路径，单锁 `LockBundle` | `execute` 取锁路径等于 `LockItem.key`，未调用 `lock()` 时不触达获取 | obtainsLockByPathFromInjectedRegistryLazily |
| 2 | 同路径复用实例 | `CuratorMutexRegistry` 对同路径连续取锁两次 | 返回同一 `InterProcessMutex` 实例 | reusesLockInstanceForSamePathInCustomRegistry |
| 3 | 单锁获取与释放 | 注入成功的 `InterProcessLock` 替身 | `lock` 后 `isHeldByCurrentThread()` 为真，`unlock` 后为假并调用底层 `release` | tracksHeldStateAcrossAcquireAndRelease |
| 4 | 联锁顺序获取与逆序释放 | 两项 `LockBundle`，注入成功替身按序记录调用 | 按 `items` 顺序获取、逆序释放 | acquiresInOrderAndReleasesInReverse |
| 5 | 联锁获取超时 | 第二把锁 `acquire` 返回 `false` | 抛 `IllegalStateException` 提示 `Lock acquire timed out`，已获取的第一把被回滚 | rollsBackAcquiredLocksAndThrowsOnTimeout |
| 6 | 获取中断 | `acquire` 抛 `InterruptedException` | 恢复中断标志并抛 `Lock acquire interrupted` | restoresInterruptFlagAndThrowsOnInterruptedAcquire |
| 7 | 释放非当前线程持有 | 未调用 `lock()` 直接 `unlock()` | 抛 `IllegalMonitorStateException` 提示 `Lock is not held by current thread` | throwsIllegalMonitorStateWhenUnlockingUnheldLock |

## 三、测试边界

- 注入的 `InterProcessLockRegistry` 与 `InterProcessLock` 替身为手工实现的进程内测试双胞胎，不连 ZooKeeper，不 mock 被测类内部协作对象；`CuratorMutexRegistry` 仅验证缓存复用，不触发 acquire。
- 断言统一 AssertJ `assertThat` / `assertThatThrownBy`，每个方法一个行为点。
- 执行方式：`mvn test`。
