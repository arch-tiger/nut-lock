# Starter 设计规范

`lock-spring-boot-starter` 的自动装配实现决策。本规范只解释实现，不新增对外行为；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。

## 一、职责边界

- starter 只做后端条件装配、模块缺失校验、`LockDefinition` Bean 自动注册与 `@NutLock` AOP 拦截，不持有业务状态，不注册 `NutLockTemplate`。
- 编程式加锁的入口为 `NutLockTemplate.begin().formatter(formatter).executor(executor)`：`LockLayers` 注册为公开 Bean，业务侧注入后取 `formatter` / `executor` 直接组装，取 `formatter` 也可传给 `NutLockCalculator` 做纯计算；不再额外注册 `NutLockOperations` 快捷入口。
- 后端模块 `lock-redisson`、`lock-curator` 以 `optional` 依赖引入，由应用按需添加；客户端 API 由后端模块传递，starter 不直接依赖第三方客户端库。

## 二、装配方式

- `NutLockProperties` 绑定 `plant-zen.nut.lock.backend`、`timeout`、`expire`；校验与条件装配共用该前缀。
- `NutLockAutoConfiguration` 构造器校验 backend 取值与所选后端模块是否就绪，模块存在性按 `ClassUtils.getDefaultClassLoader()` 判定。
- `LockLayers`（含 `LockKeyFormatter` / `LockExecutor`）由嵌套配置类按 `@ConditionalOnClass` 与 `@ConditionalOnProperty` 装配，格式化器由当前后端提供（如 `RedissonKeyFormatter`）；客户端在 `@Bean` 方法内通过 `ApplicationContext#getBean` 获取，避免库代码对应用侧 Bean 的静态注入告警，也不依赖 `@ConditionalOnBean` 的自动配置顺序；缺失时转成带 backend 与客户端类名的 `IllegalStateException`。
- `LockDefinitionRegistrar` 实现 `SmartInitializingSingleton`，在所有单例 Bean 实例化完成后通过 `getBeansOfType(LockDefinition.class)` 收集全部锁定义 Bean，经 `AopUtils.getTargetClass` 解 CGLIB/JDK 代理取真实类型作为缓存 key，逐个调用 `LockDefinition.register`；重复类型由 `register` 快路径直接返回既有实例，不调用工厂、不抛错、不告警。

## 三、AOP 拦截

- `NutLockAspect` 由 `NutLockAutoConfiguration.AopConfiguration` 在 classpath 存在 `Aspect` 与 `AopConfigUtils` 时注册为 Bean；`spring-aop` 与 `aspectjweaver` 由 starter 传递，代理由 Spring Boot `AopAutoConfiguration` 启用。
- 切点为 `@annotation(io.github.archtiger.nut.lock.core.annotation.NutLock)`；按 `AopUtils.getMostSpecificMethod` 取目标类方法，兼容 JDK 接口代理下注解只声明在实现类上的情形。
- 切面标注 `@Order(Ordered.LOWEST_PRECEDENCE - 1)`，使锁通知先于默认优先级的 `@Transactional` 通知执行。
- 用 `NutLockProperties` 构造 `LockProperties` 默认值，调用 `NutLockMethodResolver.resolve` 得到 `LockRequest`，按 `request.bindings()` 自行组装 `NutLockTemplate` 后经 `run` 执行；`ProceedingJoinPoint.proceed()` 的受检异常经 `sneakyThrow` 原样穿过 `Supplier`，由编排层 finally 路径释放锁后传播，避免吞掉异常或丢失抑制异常。
