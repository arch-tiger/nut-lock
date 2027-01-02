package io.github.archtiger.nut.lock.starter.adapter.memory;

import io.github.archtiger.nut.lock.core.memory.InMemoryKeyFormatter;
import io.github.archtiger.nut.lock.core.memory.InMemoryLockExecutor;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockComponents;
import io.github.archtiger.nut.lock.starter.autoconfigure.NutLockProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 内存后端条件装配：backend=memory 时提供进程内后端组件。
 *
 * @author LiXin
 * @since 2026/12/28
 */
@AutoConfiguration
@ConditionalOnClass(InMemoryLockExecutor.class)
@ConditionalOnProperty(prefix = "plant-zen.nut.lock", name = "backend", havingValue = "memory", matchIfMissing = true)
public class MemoryConfiguration {

    @Bean
    NutLockComponents memoryNutLockComponents(NutLockProperties properties) {
        return new NutLockComponents(
                new InMemoryKeyFormatter(properties.getKeyPrefix()),
                new InMemoryLockExecutor()
        );
    }
}
