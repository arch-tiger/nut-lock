# 基础 API 设计规范

`lock-core` 模块承载跨后端共享的契约与数据类型：方法级注解、锁标识、锁属性、单锁计算产物、获取与执行两层 SPI 及自有锁契约。本规范只解释实现，不新增对外行为；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。

## 一、职责边界

- `lock-core` 只放契约、不可变数据类型与注解解析入口；Redis / ZooKeeper 的加锁逻辑在各自后端模块，`core.memory` 提供进程内默认实现。
- 注解只表达加锁声明，`NutLockMethodResolver` 收集注解并返回 `LockRequest` 纯数据，由调用方自行组装 `NutLockTemplate`，后端实现负责实际获取与释放，设计动机见 [设计规范](../设计规范.md)。
- 后端模块依赖本模块暴露的类型，不反向依赖。

## 二、类型关系

- `LockDefinitionBinding` / `LockRequest`：注解解析结果的纯数据载体，前者保存锁定义声明类型与对应实参，是手动与自动路径统一的 `define(LockDefinitionBinding<?>)` 入参，校验统一在 `NutLockCalculator` 完成；后者保存按声明顺序的 `LockDefinitionBinding` 列表与解析后的 `LockProperties`，不依赖 `NutLockTemplate` 与 SPI。
- SPI 按 `spec`（`DistributedLock`、`AbstractDistributedLock`）、`spec.acquire`（`LockDefinition`、`KeyPartsCalculator`、`LockSpec`、`LockKeyFormatter`）、`spec.execute`（`LockExecutor`）分包，分别对应自有锁契约、获取层与执行层；释放并入 `DistributedLock`。
- `NutLock` / `Item`：方法级注解，`@NutLock.value()` 收集 `@LockItem` 数组，声明锁定义类型、锁参数入参名与时长属性；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。
- `LockDefinitionEntry` / `LockDefinition`：`LockDefinitionEntry` 保存锁定义实例与从注册类型解析的锁参数泛型，实例以 `LockDefinition` 接口暴露、不按注册类型强转（JDK 代理 Bean 以目标实现类为注册类型）；`LockDefinition.get` / `getOrThrow` 返回该条目、`register` 返回 `void`，`LockDefinition` 是缓存的唯一入口，禁止其他类越过 `LockDefinition` 直接操作 `LockDefinitionCache`。`register` 以类型本身为原始类型与缓存 key，校验类型泛型 `T` 可解析（否则抛 `IllegalStateException`），且同一类型只允许注册一次、重复注册直接抛 `IllegalStateException`，不调用工厂、不覆盖、不幂等，消息携带首次与本次注册调用点；幂等判断由调用方先经 `get` 完成。
- `NutLockMethodResolver`：注解解析入口，按 `paramName`（形参名或纯数字索引）匹配方法实参、收集声明类型与实参绑定并解析 `LockProperties`，返回 `LockRequest`，不做类型或注册校验。`paramName` 定位由 `MethodParamUtil.resolveAll` 一次性完成：同一方法所有定位表达式先定模式（全索引 / 全形参名），再批量校验，最后按序取值；混用形参名与纯数字索引抛 `IllegalStateException`。
- `LockIdentity`：锁的身份标识（namespace + 原始 key 片段列表 + 派生压缩摘要），由注解解析后产出；`compressedParts()` 为构造期派生的片段拼接压缩摘要，后端仅决定与 namespace 的组合方式。
- `LockProperties`：超时与过期属性，毫秒 `long`；`<= 0` 表示缺省。注解路径的完整时长解析由 `NutLockMethodResolver` 完成（注解 > defaults > 框架兜底常量），`NutLockCalculator.calculate` 对传入属性再经 `LockTimeUtil` 兜底，保证 `LockBundle` 为终态值；执行端只接收终态值，不再回退。
- `LockItem` / `LockBundle`：单锁计算产物（后端 key + `planText`）与一次加锁计算产物（`List<LockItem> items` + 最终 `LockProperties` + 整批 `planText`），纯数据、不含锁实现对象，是获取层产出、执行层消费的最小单元；`items` 至少一项，一项为单锁、多项为联锁（`isMultiLock()`）；单项 `planText` 由 `LockSpec.description()`、namespace、明文片段与实际 key 一次生成，整批 `planText` 按声明顺序拼接各项 `planText`。
- `LockKeyFormatter`：公开的获取层 key 格式化 SPI，供获取层定制 `LockItem.key`；内存、Redisson、Curator 各自提供实现，由 `NutLockTemplate` 持有，执行层不依赖获取层入口。实现层默认以 `LockConstant.KEY_PREFIX` 作为 key 前缀，可经构造参数指定其他前缀（starter 由 `plant-zen.nut.lock.key-prefix` 传入），自定义 formatter 由调用方自行决定是否拼接前缀。`AbstractLockKeyFormatter` 为三者的骨架：构造期传入前缀（`null` 或空白回退 `LockConstant.KEY_PREFIX`）并保存为不可变 `keyPrefix` 字段，子类通过 `keyPrefix()` 参与自身 key 拼接。
- `NutLockCalculator`：单锁与联锁纯计算入口，`define(LockDefinitionBinding<?>)` 接收锁定义声明类型与实参的绑定，分步接口 `define` → `properties` → `calculate`，`PropertiesStep` 继承 `DefineStep` 以允许追加锁定义，由 `items.size()` 区分单锁与联锁；`calculate()` 时统一按 `LockDefinition.getOrThrow(...).parameterType()` 缓存校验实参类型，再取锁定义实例并调用 `LockSpec.partsCalculator()` 生成 `LockIdentity`，经 `LockKeyFormatter.format` 与 `LockTimeUtil` 组装 `LockItem` 列表与终态 `LockProperties`，产出单个 `LockBundle`，不触碰锁实现；所有执行路径收敛于此，类型与注册校验只在此处做一次；`NutLockTemplate` 编排时一次调用本入口。
- `LockExecutor`：执行层 SPI，接收 `LockBundle`（至少一项锁项，一项单锁、多项联锁），只按后端组装延迟加锁的 `DistributedLock`，不触达后端。
- `DistributedLock` / `AbstractDistributedLock`：框架自有的延迟加锁契约与骨架实现；`lock()` 才真正获取锁，`unlock()` 释放，`isHeldByCurrentThread()` 判定持有，`description()` 透传获取阶段描述；三个后端各提供最终实现。
- `NutLockTemplate`：编排两层——收集锁定义与参数后，在 `run` 时经 `NutLockCalculator` 一次计算 `LockBundle`、`executor.execute` 组装锁并调用 `lock()`，finally 调用 `unlock()` 并捕获释放异常。

## 三、注解属性规模

注解的开关属性（在有限选项间做选择的属性，如 `autoRenewal`、`LockMode { READ, WRITE }` 等）不超过 3 个：

- 超过 3 个时优先考虑拆分注解或收敛到外部配置类，而非在注解上堆砌开关。
- 带自由值的配置属性（如 `timeout` / `expire` 等 long/String 型）不计入此限额。
- 当前 `@NutLock` 无开关属性（`value` / `timeout` / `expire` 均为配置属性），`@LockItem` 同理。

> 注：开关属性数量属于设计约定，不直接改变对外行为；新增开关时需评估是否触发此约束。

## 四、注解默认值约定

`NutLock.timeout` 与 `NutLock.expire` 的默认值为 `0`，语义为"缺省走全局默认"：

- 运行期判定统一用 `<= 0`，不用 `== -1`。
- 原因：时长类参数的合法语义是正数毫秒；`0` 与负数均无业务意义，统一收归"走全局默认"，避免哨兵值割裂。
- `NutLockMethodResolver` 按「注解 > defaults > 框架兜底常量」解析时长：注解 `> 0` 取注解，否则 `defaults > 0` 取 `defaults`，两者均 `<= 0` 时由 `LockTimeUtil` 回退 `LockConstant` 默认常量；`NutLockCalculator` 对传入属性再兜底一次，执行端直接使用 `LockBundle` 终态时长，不再回退。

> 注：默认值语义属于对外行为契约，本规范只解释实现侧如何判定；契约正文以 `README.md` 为准。

## 五、record 注释

`LockIdentity` / `LockProperties` / `LockItem` / `LockBundle` 均为 record，组件字段注释统一写在类级 Javadoc 的 `@param`，不在组件声明处另写。`LockIdentity` 仅作为 `LockKeyFormatter` 的输入与 description 拼接的中间产物，不作为 `LockItem` 或 `LockBundle` 的组件。

## 六、空值约定

- `LockProperties.timeout` 与 `expire` 均为毫秒 `long`，`<= 0` 表示缺省；框架兜底常量由 `NutLockMethodResolver`（注解路径）与 `NutLockCalculator`（编程式路径）在上层完成，其产出 `LockBundle` 中的时长必为已回退的终态值。
- 后端执行端假定 `LockBundle.properties` 为终态值，直接使用、不再回退；收到 `<= 0` 的时长视为上层违约。
