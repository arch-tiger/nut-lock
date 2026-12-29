# Starter 设计规范

`lock-spring-boot-starter` 的自动装配实现决策。本规范只解释实现，不新增对外行为；行为契约以 `README.md` 与 `docs/使用说明.md` 为准。

## 一、职责边界

- starter 只做后端条件装配、模块缺失校验与 `LockDefinition` Bean 自动注册，不持有业务状态，不注册 `NutLockTemplate`。
- 后端模块 `lock-redisson`、`lock-curator` 以 `optional` 依赖引入，由应用按需添加；客户端 API 由后端模块传递，starter 不直接依赖第三方客户端库。

## 二、装配方式

- `NutLockProperties` 绑定 `plant-zen.nut.lock.backend`、`timeout`、`expire`；校验与条件装配共用该前缀。
- `NutLockAutoConfiguration` 构造器校验 backend 取值与所选后端模块是否就绪，模块存在性按 `ClassUtils.getDefaultClassLoader()` 判定。
- `LockAcquirer` 由嵌套配置类按 `@ConditionalOnClass`、`@ConditionalOnBean` 与 `@ConditionalOnProperty` 装配；客户端通过 `ApplicationContext#getBean` 获取，避免库代码对应用侧 Bean 的静态注入告警。
- `LockDefinitionRegistrar` 实现 `SmartInitializingSingleton`，在所有单例 Bean 实例化完成后通过 `getBeansOfType(LockDefinition.class)` 收集全部锁定义 Bean，经 `AopUtils.getTargetClass` 解 CGLIB/JDK 代理取真实类型作为缓存 key，逐个调用 `LockDefinition.register`；已手动注册过的类型由 `register` 快路径直接复用，不被覆盖。
