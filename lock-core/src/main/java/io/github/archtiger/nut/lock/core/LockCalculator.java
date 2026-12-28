package io.github.archtiger.nut.lock.core;

import java.util.List;
import java.util.function.Function;

/**
 *
 * @author : LiXin
 * @description : 这里填写类的作用描述
 * @date : 2026/12/28 10:16
 */
@FunctionalInterface
public interface LockCalculator<T> extends Function<T, List<String>> {
}
