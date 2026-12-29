# 基础 API 设计规范

`lock-base` 模块承载跨后端共享的契约与数据类型：方法级注解、锁标识、锁属性、一次加锁定义。本规范只解释实现，不新增对外行为；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。

## 一、职责边界

- `lock-base` 只放契约、不可变数据类型与注解解析入口；Redis / ZooKeeper 的加锁逻辑在各自后端模块，`core.memory` 提供进程内默认实现。
- 注解只表达加锁声明，`NutLockMethodResolver` 收集注解并返回 `NutLockTemplate.Builder`，由调用方触发模板编排，后端实现负责实际获取与释放，设计动机见 [设计规范](../设计规范.md)。
- 后端模块依赖本模块暴露的类型，不反向依赖。

## 二、类型关系

- `NutLock` / `LockItem`：方法级注解，`@NutLock.value()` 收集 `@LockItem` 数组，声明锁定义类型、锁参数入参名与时长属性；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。
- `NutLockMethodResolver`：注解解析入口，按 `paramName`（形参名或纯数字索引）匹配方法实参、通过 `LockDefinition.get()` 取锁定义实例并解析 `LockProperties`，返回 `NutLockTemplate.Builder`。`paramName` 定位由 `MethodParamUtil.resolveAll` 一次性完成：同一方法所有定位表达式先定模式（全索引 / 全形参名），再批量校验，最后按序取值；混用形参名与纯数字索引抛 `IllegalStateException`。
- `LockIdentity`：锁的身份标识（namespace + 原始 key 片段列表 + 派生压缩摘要），由注解解析后产出；`compressedParts()` 为构造期派生的片段拼接压缩摘要，后端仅决定与 namespace 的组合方式。
- `LockProperties`：超时与过期属性，毫秒 `long`；`<= 0` 时执行端按默认时长处理；`fencingEnabled` 控制后端是否启用 fencing 机制，默认 `false`。
- `LockRequest`：一次加锁请求（`LockIdentity` 列表 + `LockProperties`），是后端模块消费的最小单元。三个 model record 均不提供 Builder，构造器直接收集字段。

## 三、fencing token

- `fencingEnabled` 是后端内部开关：启用时 Redisson 后端委托原生 `RFencedLock`，token 由后端生成但不向上暴露；未启用时走普通 `getLock`。
- **编程式**：`NutLockTemplate.Builder.fencingEnabled()` 链式调用开启，编排层自主决定，可按锁单独覆盖。
- **注解式**：`@NutLock` 不设 fencing 属性，走 yml 全局配置 `plant-zen.nut.lock.fencing-enabled`；注解不支持单锁覆盖，需要单锁控制时改用编程式 API。
- 设计动机：boolean 默认值无法区分"没设走全局"与"显式 false 覆盖全局"，注解式避免此歧义，单锁覆盖归编程式。

### 各后端 fencing 语义

| 后端 | `fencingEnabled=true` 时的行为 | 原因 |
| :--- | :--- | :--- |
| Redisson | 走 `redisson.getFencedLock(key)`，token 由 Redis 原生生成 | Redis 锁有租约过期，旧持有者从停顿恢复后需存储侧校验 token 拒绝过期写入 |
| Curator | 不做额外动作 | ZK 临时顺序节点 sequence 号天然单调递增，会话失效即释放，无租约过期场景，sequence 号天然承担 fencing 水位 |
| 内存 | 不做额外动作 | 单进程内 `ReentrantLock`，Lease 替换已保证互斥，无独立存储侧需要校验 token |

## 四、注解属性规模

注解的开关属性（在有限选项间做选择的属性，如 `autoRenewal`、`LockMode { READ, WRITE }` 等）不超过 3 个：

- 超过 3 个时优先考虑拆分注解或收敛到外部配置类，而非在注解上堆砌开关。
- 带自由值的配置属性（如 `timeout` / `expire` 等 long/String 型）不计入此限额。
- 当前 `@NutLock` 无开关属性（`value` / `timeout` / `expire` 均为配置属性），`@LockItem` 同理。

> 注：开关属性数量属于设计约定，不直接改变对外行为；新增开关时需评估是否触发此约束。

## 四、注解默认值约定

`NutLock.timeout` 与 `NutLock.expire` 的默认值为 `0`，语义为"缺省走全局默认"：

- 运行期判定统一用 `<= 0`，不用 `== -1`。
- 原因：时长类参数的合法语义是正数毫秒；`0` 与负数均无业务意义，统一收归"走全局默认"，避免哨兵值割裂。
- `NutLockMethodResolver` 对注解时长仅取正数，非正数交给 `LockTimeUtil` 回退全局默认时长；执行端同样经 `LockTimeUtil` 兜底。

> 注：默认值语义属于对外行为契约，本规范只解释实现侧如何判定；契约正文以 `README.md` 为准。

## 五、record 注释

`LockIdentity` / `LockProperties` / `LockRequest` 均为 record，组件字段注释统一写在类级 Javadoc 的 `@param`，不在组件声明处另写。

## 六、空值约定

- `LockProperties.timeout` 与 `expire` 均为毫秒 `long`，`<= 0` 时解析端与执行端统一回退默认时长。
- 后端执行端对 `<= 0` 的时长统一回退全局默认常量，不抛异常。
