package io.github.archtiger.nut.lock.core;

/**
 * 仅由枚举实现的锁命名空间契约。
 */
public interface LockNamespace<T, E extends Enum<E> & LockNamespace<T, E>> {
    LockSpec<T> spec();
}
