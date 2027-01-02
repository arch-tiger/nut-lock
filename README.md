# Nut Lock

面向 Java 的方法级分布式锁库：业务方法通过 `@NutLock` 声明加锁需求，省去每次手写获取 Redisson / ZooKeeper 锁及 try-catch
加解锁模板的重复代码，由后端实现按统一契约执行加锁。

## 环境要求

- JDK 17 及以上
- Maven 构建
- 使用 `NutLockMethodResolver` 的业务模块：`paramName` 写形参名时需开启 `-parameters` 编译参数；改用纯数字索引则不依赖该参数

## 模块结构

```text
nut-lock
├── lock-core                 # 注解、模型、SPI、内存锁实现
├── lock-redis                # 依赖 core + redisson
├── lock-zookeeper            # 依赖 core + curator-framework
└── lock-spring-boot-starter  # 可选，自动装配
```

## 快速上手

推荐以**独立的锁参数对象**承载锁键计算所需字段：参数对象与领域实体分离，按锁需要嵌套值对象，用 `record` 保证不可变；锁定义实现
`LockDefinition<T>` 提供锁规格，注解只引用锁定义类型与方法入参名。

### 1. 定义锁参数对象

```java
public record OrderLockParam(
        UserParam user,
        OrderIdParam order
) {
}

public record UserParam(String tenantId) {
}

public record OrderIdParam(String orderId) {
}
```

嵌套值对象按需组合：

```java
public record StockLockParam(
        WarehouseParam warehouse,
        SkuParam sku
) {
}

public record WarehouseParam(String warehouseId) {
}

public record SkuParam(String skuId) {
}
```

跨领域联锁时各锁参数对象独立构造；确需一个对象承载多个值时再组合，但每个锁定义仍只读自己需要的字段：

```java
public record CreateOrderStockLockParam(
        OrderLockParam order,
        StockLockParam stock
) {
}
```

### 2. 定义并注册锁定义类型

实现 `LockDefinition<T>`，并通过 `LockDefinition.register(...)` 预先注册无状态单例实例：

```java
public final class OrderCreateLock implements LockDefinition<OrderLockParam> {

    @Override
    public LockSpec<OrderLockParam> spec() {
        return LockSpec.<OrderLockParam>builder()
                .description("创建订单")
                .namespace("order")
                .partsCalculator(p -> List.of(p.user().tenantId(), p.order().orderId()))
                .build();
    }
}
```

```java
public final class StockDeductLock implements LockDefinition<StockLockParam> {

    @Override
    public LockSpec<StockLockParam> spec() {
        return LockSpec.<StockLockParam>builder()
                .description("库存扣减")
                .namespace("stock")
                .partsCalculator(p -> List.of(p.warehouse().warehouseId(), p.sku().skuId()))
                .build();
    }
}
```

```java
LockDefinition.register(OrderCreateLock.class, OrderCreateLock::new);
LockDefinition.register(StockDeductLock.class, StockDeductLock::new);
```

### 3. 在方法上声明锁

单锁：

```java
@NutLock({
        @LockItem(definition = OrderCreateLock.class, paramName = "orderLockParam")
})
public void createOrder(OrderCmd cmd, OrderLockParam orderLockParam) {
    // 业务处理
}
```

联锁（声明顺序即获取顺序，释放逆序）：

```java
@NutLock({
        @LockItem(definition = OrderCreateLock.class, paramName = "orderLockParam"),
        @LockItem(definition = StockDeductLock.class, paramName = "stockLockParam")
})
public void createOrderWithStock(OrderCmd cmd,
                                 OrderLockParam orderLockParam,
                                 StockLockParam stockLockParam) {
    // 业务处理
}
```

同一个锁定义在不同方法中可使用不同参数名，只要类型匹配 `T`：

```java
@NutLock({
        @LockItem(definition = OrderCreateLock.class, paramName = "param")
})
public void payOrder(OrderLockParam param) { ...}
```

### 4. 注解式调用

使用 starter 时，Spring 容器内 `@NutLock` 标注的方法由 AOP 自动加锁执行，无需手写调用。

非 Spring 环境显式调用：

```java
LockRequest request = NutLockMethodResolver.resolve(defaults, method, args);
NutLockTemplate.begin().formatter(formatter).executor(executor)
        .define(new LockDefinitionBinding<>(OrderCreateLock.class, orderLockParam)) // 按 request.bindings() 顺序逐项 define
        .properties(request.properties())
        .run(() -> service.createOrder(cmd, orderLockParam));
```

`defaults` 为全局默认 `LockProperties`（`timeout` / `expire` 为毫秒 `long`），注解 `timeout` / `expire` 大于 0 时覆盖对应默认值，
否则取 `defaults` 对应值，两者均 `<= 0` 时直接取框架默认时长（见核心规则的取值顺序）；无返回值业务调用 `runWithoutResult`。

### 5. 锁计算产物

不经托管执行、只想自行装配原生锁时，使用 `NutLockCalculator.begin().formatter(formatter).define(new LockDefinitionBinding<>(MyLock.class, myLockParam))[.define(...)].properties(properties).calculate()`：获取层对外开放，`formatter` 为公开的 `LockKeyFormatter` SPI（后端各提供一种实现，也可自定义）用于生成 `LockItem.key`；`define` 可多次调用，一项为单锁、多项为联锁，统一产出 `LockBundle`（`items()` 为按声明顺序的 `List<LockItem>`，每项含后端实际 key 与单锁 `planText`；`properties()` 为回退后的最终 `LockProperties`；`planText()` 为按声明顺序拼接各项 `planText` 的整批锁方案文本；`isMultiLock()` 由 `items().size() > 1` 判定），纯数据，不含任何锁实现对象；`KeyPartsCalculator` 在 `calculate()` 时才执行，不创建、不获取锁，也不负责释放。

### 6. 约定

- 锁参数对象独立于领域实体，字段按锁需要定义，可嵌套值对象；用 `record` 或不可变类，不用 `Map<String, Object>`；一个锁定义的
  `T` 固定。
- `LockDefinition.spec()` 的实现方式与缓存策略由使用者自行决定，框架只按类型缓存 `LockDefinition` 实例，不干预 `spec()` 的实现。
- `KeyPartsCalculator` 为纯函数，只读锁参数字段，返回单锁 key 片段；不查库、不调远程、不读 Spring 上下文；空列表、`null`、空片段视为配置错误。片段按原样以 NUL 字符（`\u0000`）拼接后压缩，框架不转义用户数据；片段自身含该分隔符时构造期报错。
- `definition` 必须是实现 `LockDefinition<T>` 且已通过 `LockDefinition.register` 注册的具体实现类（与注册 key 一致；starter 自动注册以目标实现类为 key，写接口或父类会在运行期报未注册），`paramName` 必填，为对应方法入参的形参名（需
  `-parameters`）或纯数字形参索引，类型可赋给 `T`；同一方法所有 `paramName` 同为形参名或同为纯数字索引，禁止混用；`value()`
  至少一项。
- `timeout` / `expire` 为 0 或负数均走全局默认。

后端实现见 `lock-redis` 与 `lock-zookeeper`，`lock-spring-boot-starter` 按配置装配获取层与执行层组件。

## 核心规则

- `@NutLock` 标注在方法上，运行期保留；`value()` 为 `@LockItem` 数组，声明顺序即锁获取顺序，一项为单锁、多项为联锁。使用 starter 时注解也可写在接口或父类方法上，从当前类沿继承链向上取第一个注解，子类/实现类注解整体覆盖接口与父类注解（见 [使用说明](docs/使用说明.md)）。
- `@LockItem` 的 `definition` 指定实现 `LockDefinition` 的具体实现类（含 namespace 与 key 计算规则；与注册 key 一致，不写接口或父类），`paramName`
  指定锁参数对象的方法入参：写形参名（需开启 `-parameters`）或纯数字形参索引（如 `1`，不依赖编译形参名）；同一方法的所有
  `paramName` 必须同为形参名或同为纯数字索引，禁止混用。
- `timeout` 为获取锁超时时间，`expire` 为锁过期时间，单位毫秒；两者各自按「`@NutLock` 方法注解 > Spring 配置 `plant-zen.nut.lock.timeout` / `expire` > 框架默认」取值：注解 `> 0` 取注解，否则 Spring 配置 `> 0` 取配置，注解与配置均 `<= 0`（含缺省 `0`）直接取框架默认（`timeout` `3000`、`expire` `30000`），不抛异常。注解沿类层级就近整体覆盖（不逐属性合并），子类/实现类注解覆盖父类/接口注解；未声明的时长不继承上层注解，按上述顺序回落。
- `LockBundle`（`List<LockItem> items` + 最终 `LockProperties` + 整批 `planText`）是获取层产出、执行层消费的最小单元；`LockItem` 含后端实际 key 与单锁 `planText`；`planText` 在获取阶段一次生成，含锁规格描述、namespace、明文片段与实际 key，供异常与日志使用；`items` 至少一项，一项为单锁、多项为联锁（`isMultiLock()`）；`LockIdentity.namespace` 非空白且不含 `/`（ZK 单段路径名约束），`parts` 非空列表、不含 `null`、空片段或 NUL 分隔符，非法值在构造期即报错；`LockProperties` 的 `timeout` / `expire` 为毫秒 `long`，`<= 0` 时回退框架默认兜底时长（`3000` / `30000`）。
- 获取与执行两层 SPI 加框架自有 `DistributedLock`：获取层由 `LockKeyFormatter`（后端 key 格式化 SPI，内存、Redisson、Curator 各自提供实现）与 `NutLockCalculator`（单锁与联锁纯计算入口）承担；执行层 `LockExecutor` 消费 `LockBundle`（至少一项锁项，一项为单锁、多项为联锁）组装延迟加锁的 `DistributedLock`，调用 `DistributedLock.lock()` 时才真正加锁；`DistributedLock` 提供 `lock()` / `unlock()` / `isHeldByCurrentThread()` / `description()`，不继承 JDK `Lock` 或 `AutoCloseable`。`NutLockTemplate` 编排 `NutLockCalculator` 一次计算 → `executor.execute` → `lock()`，finally 调 `unlock()` 并捕获释放异常。
- `NutLockMethodResolver` 是方法注解解析入口：根据方法入参收集 `@NutLock` / `@LockItem` 的锁定义、锁参数与属性，返回 `LockRequest` 纯数据（按声明顺序的 `LockDefinitionBinding` 列表与属性），由调用方自行组装   `NutLockTemplate` 并以 `run` / `runWithoutResult` 加锁执行。锁定义缓存条目只通过 `LockDefinition.get()`
  / `getOrThrow()` 获取，实例由条目的 `instance()` 取得，未注册时报错；使用 starter 时，容器内所有实现 `LockDefinition` 的 Bean 在启动后自动注册，应用也可自行通过
  `LockDefinition.register(...)` 预注册（以具体实现类本身为原始类型与缓存 key；类型泛型 `T` 不可解析抛 `IllegalStateException`）；同一类型重复注册抛 `IllegalStateException`，不覆盖、不静默忽略；使用 starter 时同类型存在多个 Bean（含手动预注册与 Bean 并存）同样启动报错。
- `lock-spring-boot-starter` 通过 `plant-zen.nut.lock.backend`（`redis`、`zookeeper` 或 `memory`）条件装配对应的
  `LockKeyFormatter` / `LockExecutor` 组件；未配置时默认为 `memory`（进程内实现，仅当前 JVM 互斥，不跨实例）；所选后端模块未引入或对应客户端 Bean（`RedissonClient` / `CuratorFramework`）缺失时启动报错提示依赖。
  `plant-zen.nut.lock.timeout` / `expire` 配置全局默认超时与过期（毫秒，默认 `3000` / `30000`）；`plant-zen.nut.lock.key-prefix` 配置全局锁 key 前缀（默认 `nut_lock`，空白回退默认值）。`NutLockTemplate` 不注册为
  Bean。`NutLockComponents`（封装当前后端 `LockKeyFormatter` 与 `LockExecutor`）注册为公开 Bean，业务侧注入后取 `formatter`
  传给 `NutLockCalculator` 纯计算锁信息，或自行组装 `NutLockTemplate` 编程式加锁。
- `lock-spring-boot-starter` 通过 Spring AOP 自动拦截 Spring 容器内 `@NutLock` 标注的方法，按 `NutLockMethodResolver` →
  `NutLockTemplate` 执行，全局默认时长取 `plant-zen.nut.lock.timeout` / `expire`；切面顺序遵循 Spring 显式 Order 契约，固定取 `Ordered.LOWEST_PRECEDENCE - 1`（事务通知默认 `Ordered.LOWEST_PRECEDENCE`），保证锁先于事务执行并覆盖事务提交；不开放配置，也不运行期探测事务顺序。应用若显式调整事务通知顺序（如 `@EnableTransactionManagement(order = ...)`），须自行保证其不小于 `Ordered.LOWEST_PRECEDENCE`，否则锁会落入事务内。非 Spring 环境仍可显式调用 `NutLockMethodResolver.resolve(...)`。

## 设计取舍

- **不提供自动续期**：生产环境自动续期不可控，锁过期时间固定，不实现 watchdog 自动续期。由编排层在正常与异常路径统一调用 `DistributedLock.unlock()` 释放；崩溃后锁按 `expire` 到期自然释放，避免续期任务在 JVM 假死时一直占锁。
- **不使用 SpEL 计算 key**：锁 key 不在注解里写表达式，而是收敛为 `LockDefinition.spec()` 中的 `KeyPartsCalculator` 纯 Java
  方法，保证 key 逻辑可跳转、可单测、可 code review，避免 SpEL 上下文约定膨胀与腐化。

## 职责分工

### 获取

| 分布式锁场景 | NutLock 核心层 | 后端实现层 | 说明 |
| :--- | :---: | :---: | :--- |
| `timeout`（等待时间） | ✅ | ❌ | `<= 0` 由框架回退全局默认，后端直接收到最终值 |
| `expire`（过期时间） | ❌ | ✅ | Redis `leaseTime` / 内存租期；ZK 不参与加锁，依赖临时节点与会话 |
| 联锁 `timeout` 等待语义 | ❌ | ✅ | 框架不统一，按各后端官方语义；强行统一会影响相关实现库的属性配置 |
| 实际加锁（`tryLock` 阻塞等待） | ❌ | ✅ | `DistributedLock.lock()` 各后端实现 |
| 联锁获取（多把锁同时获取） | ❌ | ✅ | Redisson `MultiLock` / Curator 联锁 |

### 执行

| 分布式锁场景 | NutLock 核心层 | 后端实现层 | 说明 |
| :--- | :---: | :---: | :--- |
| 自动续期 | ❌ | ❌ | 都不做——生产环境续期不可控 |

### 释放

| 分布式锁场景 | NutLock 核心层 | 后端实现层 | 说明 |
| :--- | :---: | :---: | :--- |
| 释放异常捕获（不覆盖业务异常） | ✅ | ❌ | `NutLockTemplate.releaseQuietly` |

## 后端实现差异

| 对比项         | 内存（`memory`）                                                  | Redisson（`redis`）                                                                                                 | Curator（`zookeeper`）                                                                  |
|:---------------|:------------------------------------------------------------------|:--------------------------------------------------------------------------------------------------------------------|:----------------------------------------------------------------------------------------|
| 互斥范围       | 当前 JVM 进程内                                                   | Redis 跨实例                                                                                                        | ZooKeeper 跨实例                                                                        |
| 锁 key         | `namespace:<32位十六进制>`                                        | `namespace:<32位十六进制>`                                                                                          | `/namespace/<32位十六进制>`                                                             |
| 过期依据       | 固定 `expire`，不续期，到期自动失效                              | 固定 `expire`（`leaseTime`），不启用 watchdog                                                                       | `expire` 不参与加锁，依赖 ZK 临时顺序节点与会话存活                                     |
| 联锁 `timeout` | 每把各等 `timeout`，总等待可达 N×`timeout`                        | 整批共享 `remainTime`，总等待受 `timeout` 约束                                                                      | 每把各等 `timeout`，总等待可达 N×`timeout`                                              |
| 联锁 `unlock`  | 逆序释放并校验全部成功，少一把即抛 `IllegalMonitorStateException` | `RedissonMultiLock.unlock()` 逐把释放，任一把抛 `IllegalMonitorStateException` 即中断遍历，其余子锁由 `expire` 兜底 | 先要求全部持有，否则抛 `IllegalMonitorStateException`；通过后逆序逐把释放并忽略单把失败 |
| 持有状态判定   | 全部租期未到期且仍为当前映射、当前线程持有                        | 各子锁 `isHeldByCurrentThread` 全为真                                                                               | 全部子锁已获取且未释放                                                                  |

> 联锁 `timeout` 按各后端官方联锁语义执行，不强行统一总等待时长，以免干扰各库自身配置；联锁 `unlock` 行记录当前实现差异。

## 文档

- [使用说明](docs/使用说明.md)：使用指南、边界与异常
- [文档索引](docs/文档索引.md)：代码与文档对应关系
