# Nut Lock

面向 Java 的方法级分布式锁库：业务方法通过 `@NutLock` 声明加锁需求，省去每次手写获取 Redisson / ZooKeeper 锁及 try-catch 加解锁模板的重复代码，由后端实现按统一契约执行加锁。

## 核心规则

- `@NutLock` 标注在方法上，运行期保留。
- `lock` 指定实现 `LockDefinition` 的枚举类型（含 namespace 与 key 计算规则），`param` 指定锁参数对象的方法入参名。
- `timeout` 为获取锁超时时间，`expire` 为锁过期时间，单位毫秒；缺省 `0` 表示走全局默认。
- `multiLock` 为分布式锁联锁开关，缺省 `false`（不启用联锁，单锁）；`true` 启用联锁，将关联的多把锁作为一个整体加解锁。
- `LockRequest`（`LockIdentity` + `LockProperties`）是后端消费的最小单元；`expire` 可为 null，由后端默认机制维持并兜底释放。
- `LockAcquirer` 是后端获取锁 SPI：接收 `LockRequest`（`LockProperties` 已是全局默认填充后的最终值），获取锁并返回 `DistributedLock`（已获取的锁句柄，继承 JDK `Lock`）；「获取→执行→释放」的编排由 `NutLockTemplate` 承担，加锁失败由后端抛异常。
- `lock-spring-boot-starter` 通过 `plant-zen.nut.lock.backend`（`redis` 或 `zookeeper`）条件装配对应的 `LockAcquirer` Bean；所选后端模块未引入时启动报错提示依赖。`NutLockTemplate` 不注册为 Bean。

## 环境要求

- JDK 17 及以上
- Maven 构建

## 模块结构

```text
nut-lock
├── lock-core                 # 注解、模型、SPI、LockAcquirer
├── lock-redisson             # 依赖 core + redisson
├── lock-curator              # 依赖 core + curator-framework
└── lock-spring-boot-starter  # 可选，自动装配
```

## 快速上手

推荐以**独立的锁参数对象**承载锁键计算所需字段：参数对象与领域实体分离，按锁需要嵌套值对象，用 `record` 保证不可变；枚举按领域划分并绑定 `LockSpec<T>`，注解只引用枚举值与方法入参名。

### 1. 定义锁参数对象

```java
public record OrderLockParam(
        UserParam user,
        OrderIdParam order
) {}

public record UserParam(String tenantId) {}

public record OrderIdParam(String orderId) {}
```

嵌套值对象按需组合：

```java
public record StockLockParam(
        WarehouseParam warehouse,
        SkuParam sku
) {}

public record WarehouseParam(String warehouseId) {}

public record SkuParam(String skuId) {}
```

跨领域联锁时各锁参数对象独立构造；确需一个对象承载多个值时再组合，但每个锁定义仍只读自己需要的字段：

```java
public record CreateOrderStockLockParam(
        OrderLockParam order,
        StockLockParam stock
) {}
```

### 2. 定义锁定义枚举

```java
public enum OrderLock implements LockDefinition<OrderLockParam, OrderLock> {

    CREATE(LockSpec.<OrderLockParam>builder()
            .description("创建订单")
            .namespace("order")
            .calculator(p -> KeyCalculator.keys(p.user().tenantId(), p.order().orderId()))
            .build()),

    CANCEL(LockSpec.<OrderLockParam>builder()
            .description("取消订单")
            .namespace("order")
            .calculator(p -> KeyCalculator.keys(p.user().tenantId(), p.order().orderId()))
            .build());

    private final LockSpec<OrderLockParam> spec;

    OrderLock(LockSpec<OrderLockParam> spec) {
        this.spec = spec;
    }

    @Override
    public LockSpec<OrderLockParam> spec() {
        return spec;
    }
}
```

```java
public enum StockLock implements LockDefinition<StockLockParam, StockLock> {

    DEDUCT(LockSpec.<StockLockParam>builder()
            .description("库存扣减")
            .namespace("stock")
            .calculator(p -> KeyCalculator.keys(p.warehouse().warehouseId(), p.sku().skuId()))
            .build());

    private final LockSpec<StockLockParam> spec;

    StockLock(LockSpec<StockLockParam> spec) {
        this.spec = spec;
    }

    @Override
    public LockSpec<StockLockParam> spec() {
        return spec;
    }
}
```

### 3. 在方法上声明锁

单锁：

```java
@NutLock(lock = OrderLock.CREATE, param = "orderLockParam")
public void createOrder(OrderCmd cmd, OrderLockParam orderLockParam) {
    // 业务处理
}
```

联锁（声明顺序即获取顺序，释放逆序）：

```java
@NutMultiLock({
    @NutLock(lock = OrderLock.CREATE, param = "orderLockParam"),
    @NutLock(lock = StockLock.DEDUCT, param = "stockLockParam")
})
public void createOrderWithStock(OrderCmd cmd,
                                 OrderLockParam orderLockParam,
                                 StockLockParam stockLockParam) {
    // 业务处理
}
```

同一个锁定义在不同方法中可使用不同参数名，只要类型匹配 `T`：

```java
@NutLock(lock = OrderLock.CREATE, param = "param")
public void payOrder(OrderLockParam param) { ... }
```

### 4. 约定

- 锁参数对象独立于领域实体，字段按锁需要定义，可嵌套值对象；用 `record` 或不可变类，不用 `Map<String, Object>`；一个锁定义的 `T` 固定。
- `KeyCalculator` 为纯函数，只读锁参数字段，返回单锁 key 片段（按顺序拼接）；不查库、不调远程、不读 Spring 上下文；空列表、`null`、空片段视为配置错误。
- `lock` 必须是实现 `LockDefinition` 的枚举值，`param` 必填且对应方法入参、类型可赋给 `T`；`@NutLock` 与 `@NutMultiLock` 互斥，联锁至少两个锁定义。
- `timeout`/`expire` 为 0 走全局默认，负数启动报错；联锁以 `@NutMultiLock` 组级值为准，嵌套 `@NutLock` 的忽略。

当前仓库仅提供 `lock-core` 契约与数据类型，后端加锁实现尚未发布。

## 文档

- [使用说明](docs/使用说明.md)：使用指南、边界与异常
- [文档索引](docs/文档索引.md)：代码与文档对应关系
