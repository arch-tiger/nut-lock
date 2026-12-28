# Nut Lock

面向 Java 的方法级分布式锁库：业务方法通过 `@NutLock` 声明加锁需求，省去每次手写获取 Redisson / ZooKeeper 锁及 try-catch 加解锁模板的重复代码，由后端实现按统一契约执行加锁。

## 核心规则

- `@NutLock` 标注在方法上，运行期保留。
- `namespace` 隔离业务域，`key` 定位同一把锁，二者共同确定锁的唯一标识。
- `timeout` 为获取锁超时时间，`expire` 为锁过期时间，单位毫秒；缺省 `0` 表示走全局默认。
- `multiLock` 为分布式锁联锁开关，缺省 `false`（不启用联锁，单锁）；`true` 启用联锁，将关联的多把锁作为一个整体加解锁。
- `LockDefinition`（`LockKey` + `LockProperties`）是后端消费的最小单元；`expire` 可为 null，由后端默认机制维持并兜底释放。

## 环境要求

- JDK 17 及以上
- Maven 构建

## 快速上手

```java
@NutLock(namespace = "order", key = "#orderId", timeout = 1000, expire = 30000)
public void closeOrder(String orderId) {
    // 业务处理
}
```

启用联锁：

```java
@NutLock(namespace = "order", key = "#orderId", multiLock = true)
public void transfer(String orderId) {
    // 业务处理
}
```

当前仓库仅提供 `lock-base` 契约与数据类型，后端加锁实现尚未发布。

## 文档

- [使用说明](docs/使用说明.md)：使用指南、边界与异常
- [文档索引](docs/文档索引.md)：代码与文档对应关系
