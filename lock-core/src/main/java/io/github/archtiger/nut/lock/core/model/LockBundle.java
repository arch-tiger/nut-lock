package io.github.archtiger.nut.lock.core.model;

import lombok.Builder;

import java.util.List;
import java.util.Objects;

/**
 * 一次加锁计算产物：按声明顺序的锁项列表、最终生效属性与整批诊断描述，不含锁实现对象与锁身份。
 *
 * @param items       按声明顺序的锁项列表，至少一项；一项为单锁，多项为联锁
 * @param properties  最终生效的锁属性（timeout / expire，毫秒），已完成默认值解析，后端直接取用、不再二次回退
 * @param planText   获取阶段按声明顺序拼接各项 LockItem.planText 的整批锁方案文本，供异常信息与日志使用
 * @author LiXin
 * @since 2026/12/30
 */
@Builder
public record LockBundle(
        List<LockItem> items,
        LockProperties properties,
        String planText
) {
    public LockBundle {
        Objects.requireNonNull(items, "items must not be null");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
        items = List.copyOf(items);
        Objects.requireNonNull(properties, "properties must not be null");
        Objects.requireNonNull(planText, "planText must not be null");
    }

    public boolean isMultiLock() {
        return items.size() > 1;
    }
}
