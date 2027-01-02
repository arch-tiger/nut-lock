# Starter 设计规范

`lock-spring-boot-starter` 的自动装配实现决策。本规范只解释实现，不新增对外行为；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。

## 一、职责边界

- starter 只做后端条件装配、模块缺失校验、`LockDefinition` Bean 自动注册与 `@NutLock` AOP 拦截，不持有业务状态，不注册 `NutLockTemplate`。
- 编程式加锁的入口为 `NutLockTemplate.begin().formatter(formatter).executor(executor)`：`NutLockComponents` 注册为公开 Bean，业务侧注入后取 `formatter` / `executor` 直接组装，取 `formatter` 也可传给 `NutLockCalculator` 做纯计算；不再额外注册 `NutLockOperations` 快捷入口。
- starter 按职责分包：`adapter` 下 `memory` / `redis` / `zookeeper` 承载各后端装配与 Spring 注册表适配；其余归入 `autoconfigure`（`NutLockAutoConfiguration` 与 `NutLockProperties` / `NutLockComponents`）、`aop`（`NutLockAspect`）、`registry`（`LockDefinitionRegistrar`）。`@AutoConfiguration` 仅 `NutLockAutoConfiguration` 与 adapter 下三个后端配置类，经 `AutoConfiguration.imports` 统一登记；AOP 与锁定义注册由 `NutLockAutoConfiguration` 以 `@Bean` 装配。
- 后端模块 `lock-redis`、`lock-zookeeper` 以 `optional` 依赖引入，由应用按需添加；客户端 API 由后端模块传递，starter 不直接依赖第三方客户端库。

## 二、装配方式

- `NutLockProperties` 绑定 `plant-zen.nut.lock.backend`、`timeout`、`expire`、`key-prefix`；校验与条件装配共用该前缀，`key-prefix` 由各后端配置传给对应格式化器构造器，空白由格式化器骨架回退 `LockConstant.KEY_PREFIX`。
- `NutLockAutoConfiguration` 构造器校验 backend 取值与所选后端模块是否就绪，模块存在性按 `ClassUtils.getDefaultClassLoader()` 判定；同一配置类以 `@Bean` 注册 `NutLockAspect` 与 `LockDefinitionRegistrar`。
- `NutLockComponents`（含 `LockKeyFormatter` / `LockExecutor`）由各后端的 `@AutoConfiguration`（`RedisConfiguration`、`ZookeeperConfiguration`、`MemoryConfiguration`）按 `@ConditionalOnClass` 与 `@ConditionalOnProperty` 装配，格式化器由当前后端提供（如 `RedissonKeyFormatter`）；客户端在 `@Bean` 方法内通过 `ApplicationContext#getBean` 获取，避免库代码对应用侧 Bean 的静态注入告警，也不依赖 `@ConditionalOnBean` 的自动配置顺序；缺失时转成带 backend 与客户端类名的 `IllegalStateException`。
- ZooKeeper 锁实例注册表由 `ZookeeperConfiguration` 注册 `CuratorMutexRegistry` Bean 供 `CuratorLockExecutor` 使用；不引入 Spring Integration `ZookeeperLockRegistry` 依赖，ZooKeeper 锁互斥由 ZK 路径（`/nut_lock/<namespace>/<摘要>`）保证，与缓存实现无关。
- `LockDefinitionRegistrar` 由 `NutLockAutoConfiguration` 注册为 Bean，实现 `SmartInitializingSingleton`，在所有单例 Bean 实例化完成后通过 `getBeansOfType(LockDefinition.class)` 收集全部锁定义 Bean，以 `AopUtils.getTargetClass` 取得的原始实现类（普通 Bean 为自身类，CGLIB 与 JDK 代理为目标实现类）作为缓存 key，实例直接用容器内 Bean 经 `LockDefinition.register(type, supplier)` 写入缓存；不做运行期 `type.cast`，条目实例以 `LockDefinition` 接口暴露，类型泛型不可解析时启动失败；重复注册与泛型校验统一由 `LockDefinition.register` 判定，同类型多个 Bean 或手动注册与 Bean 并存时均启动失败，starter 不另设判重逻辑。

## 三、AOP 拦截

- `NutLockAspect` 由 `NutLockAutoConfiguration` 在 classpath 存在 `AopConfigUtils` 时注册为标准 Spring `PointcutAdvisor` Bean（继承 `AbstractPointcutAdvisor` 并实现 `MethodInterceptor`），不依赖 AspectJ；代理由 Spring Boot `AopAutoConfiguration` 启用。
- 切点使用 `AnnotationMethodMatcher(NutLock.class, true)` 的继承查找语义，命中实现类、父类与接口方法上的 `@NutLock`；注解解析从 `AopUtils.getMostSpecificMethod` 得到的当前类方法开始，用 Spring 原生 `MergedAnnotations.from(method, TYPE_HIERARCHY)` 沿类型层级就近查找，顺序为「当前类方法自身 → 父类链 → 接口方法」，与 Spring 事务注解的层级语义一致，子类/当前类注解始终优先并整体覆盖上层注解，未声明的时长不继承上层注解，按「注解 > 全局配置 > 框架默认」回落。`MergedAnnotation.getSource()` 返回真正声明注解的方法，`lock-core` 不依赖 Spring，已确定的注解与该声明方法经 `NutLockMethodResolver.resolve(annotation, ..., declaringMethod, ...)` 重载传入，形参名以声明方法为准，避免 JDK 代理下误用实现类方法形参名。不额外做外层缓存：继承链查找的开销主要在反射（方法数组、直接声明注解数组），Spring `MergedAnnotations` 底层已用软引用缓存这些反射结果，稳态期 JIT 又会将「已知方法 → 解析结果」折叠为常量，外层缓存边际收益趋近于零。
- 切面顺序遵循 Spring 显式 Order 契约：构造期固定 `setOrder(Ordered.LOWEST_PRECEDENCE - 1)`，高于默认优先级事务通知（`Ordered.LOWEST_PRECEDENCE`）；不开放配置，也不扫描容器内其他 Advisor 动态计算顺序，避免 Advisor 间相互探测与排序结果不确定。应用显式调整事务 order 时需自行保证其不小于 `Ordered.LOWEST_PRECEDENCE`。
- 用 `NutLockProperties` 构造 `LockProperties` 默认值，调用 `NutLockMethodResolver.resolve` 得到 `LockRequest`，按 `request.bindings()` 自行组装 `NutLockTemplate` 后经 `run` 执行；`MethodInvocation.proceed()` 的受检异常经 `sneakyThrow` 原样穿过 `Supplier`，由编排层 finally 路径释放锁后传播，避免吞掉异常或丢失抑制异常。
