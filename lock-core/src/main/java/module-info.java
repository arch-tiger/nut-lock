/**
 * 锁核心模块：注解、模型、SPI 与进程内默认实现。
 */
module io.github.archtiger.nut.lock.core {

    requires org.jspecify;
    requires org.slf4j;
    requires net.openhft.hashing;
    requires static lombok;

    exports io.github.archtiger.nut.lock.core;
    exports io.github.archtiger.nut.lock.core.annotation;
    exports io.github.archtiger.nut.lock.core.constant;
    exports io.github.archtiger.nut.lock.core.memory;
    exports io.github.archtiger.nut.lock.core.model;
    exports io.github.archtiger.nut.lock.core.spec;
    exports io.github.archtiger.nut.lock.core.spec.acquire;
    exports io.github.archtiger.nut.lock.core.spec.execute;

    exports io.github.archtiger.nut.lock.core.internal.utils
            to io.github.archtiger.nut.lock.redis,
               io.github.archtiger.nut.lock.zookeeper;

    opens io.github.archtiger.nut.lock.core to org.junit.platform.commons;
    opens io.github.archtiger.nut.lock.core.internal.utils to org.junit.platform.commons;
    opens io.github.archtiger.nut.lock.core.memory to org.junit.platform.commons;
    opens io.github.archtiger.nut.lock.core.spec.acquire to org.junit.platform.commons;
}
