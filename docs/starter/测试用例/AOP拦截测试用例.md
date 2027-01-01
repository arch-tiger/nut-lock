# AOP 拦截测试用例

## 一、测试对象与范围

`NutLockAspect` 对 Spring 容器内 `@NutLock` 方法的自动拦截：锁计算产物组装、全局默认时长、注解层级查找（实现类/子类方法优先，接口与父类方法作为可覆盖的默认值）、异常传播、ordersAspectBeforeTransactionAdvice，以及注解解析空值 / 缺失路径的防御校验；不涉及后端模块差异。

## 二、用例清单

| 编号 | 场景 | 前置条件 / 输入 | 预期结果 | 对应测试方法 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 单锁拦截 | 调用 `TargetService.single("o1")` | 捕获一个 `LockBundle`，`LockItem.key()` 为 `order:xxh3摘要` | interceptsSingleLockMethodAndBuildsSingleLockInfo |
| 2 | 联锁顺序 | 调用 `TargetService.multi("o1", "s1")` | `LockBundle.items()` 的 `LockItem.key()` 按声明顺序包含 order 与 stock 两把锁 | interceptsMultiLockInDeclarationOrder |
| 3 | 全局默认时长 | `plant-zen.nut.lock.timeout=1000`、`expire=5000`，调用 `single` | `LockBundle.properties()` 的 `timeout()` / `expire()` 为 `1000` / `5000` | usesGlobalDefaultPropertiesInAspect |
| 4 | 注解时长覆盖 | `plant-zen.nut.lock.timeout=1000`、`expire=5000`，调用 `customProperties` | `LockBundle.properties()` 的 `timeout()` / `expire()` 为 `200` / `600` | annotationPropertiesOverrideGlobalProperties |
| 5 | 受检异常传播 | 调用声明抛 `IOException` 的注解方法 | `IOException` 原样抛出，锁已释放 | propagatesCheckedBusinessExceptionAndReleasesLock |
| 6 | 计算期异常 | 调用使用未注册 `LockDefinition` 的注解方法 | 抛 `IllegalStateException` 提示未注册，业务方法未执行 | skipsBusinessMethodWhenDefinitionIsUnregistered |
| 7 | 锁在事务外 | 注册默认优先级通知模拟 `@Transactional`，调用 `withTx` | 事务通知执行时另一线程无法获取同一把锁 | ordersAspectBeforeTransactionAdvice |
| 8 | 接口代理 | `spring.aop.proxy-target-class=false`，注解声明在实现类方法上 | 通过接口调用仍被拦截并产出单锁信息 | resolvesImplementationAnnotationUnderJdkProxy |
| 9 | 接口方法注解（JDK 代理） | `spring.aop.proxy-target-class=false`，接口方法标注 `@NutLock`，实现类方法无注解 | 捕获一个锁项，key 为接口注解声明的锁 | resolvesInterfaceAnnotationUnderJdkProxy |
| 10 | 接口方法注解（CGLIB 代理） | 默认 CGLIB 代理，接口方法标注 `@NutLock`，实现类方法无注解 | 捕获一个锁项，key 为接口注解声明的锁 | resolvesInterfaceAnnotationUnderCglibProxy |
| 11 | 实现类注解覆盖接口注解锁项 | 接口与实现类方法各标注 `@NutLock`，实现类换用另一把锁 | 捕获的锁项 key 取实现类注解 | prefersImplementationAnnotationOverInterfaceAnnotation |
| 12 | 实现类注解覆盖接口注解时长 | 同上，实现类注解指定 `timeout=200`、接口为 `1000` | `LockBundle.properties().timeout()` 为 `200` | overridesInterfacePropertiesWithImplementationAnnotation |
| 13 | 子类覆写优先于父类 | 三层继承，父类与子类覆写方法各标注 `@NutLock` | 捕获的锁项 key 取子类注解 | prefersSubclassOverriddenAnnotation |
| 14 | 多层继承回退父类 | 中间类与子类无注解，父类方法标注 `@NutLock(timeout=1000)` | `LockBundle.properties().timeout()` 为 `1000` | fallsBackToSuperclassMethodAnnotation |
| 15 | 形参名按声明方法解析（JDK 代理） | `spring.aop.proxy-target-class=false`，接口方法标注 `@NutLock(paramName="orderId")`，实现类同方法形参名为 `rawId` | 正常产出单锁信息，无 `Cannot find parameter` 异常 | resolvesParameterNamesFromInterfaceMethod |
| 16 | 父类链优先于接口 | 当前类无注解，父类同签名方法标注 `StockLock`，接口同签名方法标注 `OrderLock` | 捕获的锁项 key 取父类注解的 StockLock | prefersSuperclassAnnotationOverInterfaceAnnotation |
| 17 | 异常切点强制命中未注解方法 | 自定义切点仅匹配无 `@NutLock` 的 `TargetService.unannotated()` | 抛 `IllegalStateException`，消息含 `Pointcut matched but @NutLock annotation not found`，业务方法未执行 | rejectsUnannotatedMethodWhenPointcutForcesMatch |
| 18 | 手工构造空方法调用 | `MethodInvocation.getMethod()` 返回 `null`，直接调用 `NutLockAspect.invoke` | 抛 `IllegalStateException`，消息为 `Method invocation method is null` | throwsOnNullMethodInvocation |
| 19 | 无目标实例 | 直接调用 `invoke`，`getThis()` 为 `null`，方法为接口上标注 `@NutLock` 的方法 | 按方法自身注解解析并完成加锁，`LockItem.key()` 为 `order:xxh3摘要` | resolvesFromMethodAnnotationWithoutTargetInstance |
| 20 | 泛型桥接方法 | 泛型接口方法标注 `@NutLock`，实现类特化泛型实参 | 经泛型接口调用仍被拦截，锁项 key 取接口注解 | resolvesInterfaceAnnotationOnBridgeMethod |
| 21 | 目标本身是 JDK 动态代理 | `spring.aop.proxy-target-class=false`，Bean 为手写 JDK 动态代理包装的实现类 | 仍被拦截并产出接口注解声明的锁项 | resolvesInterfaceAnnotationOnJdkDynamicProxy |

## 三、测试边界

- `ApplicationContextRunner` 启动 `AopAutoConfiguration` 与 `NutLockAutoConfiguration` 最小上下文；以 `CapturingExecutor`（`InMemoryLockExecutor` 子类）与对应 `NutLockComponents` 作为 `@Primary` Bean 捕获 `LockBundle`，不 mock 内部协作对象。
- 用例 17 注册 `NutLockAspect` 子类放大切点（仅匹配未注解方法）模拟切点与注解查找偏差；用例 18、19 以手写 `MethodInvocation` 替身直接调用 `NutLockAspect.invoke`，覆盖空方法与无目标实例分支。
- 用例 7 以默认优先级（`Ordered.LOWEST_PRECEDENCE`）AspectJ 通知模拟 `@Transactional`，验证切面 `Ordered.LOWEST_PRECEDENCE - 1` 先于事务通知执行；切面顺序不扫描其他 Advisor，故无事务 order 相关用例。
- 断言统一使用 AssertJ `assertThat` / `assertThatThrownBy`，每个测试方法只断言一个行为点；执行方式：`mvn test`。
