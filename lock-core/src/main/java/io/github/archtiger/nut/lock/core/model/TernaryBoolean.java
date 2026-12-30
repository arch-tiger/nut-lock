package io.github.archtiger.nut.lock.core.model;

/**
 * 三态布尔值：区分「显式 true」「显式 false」「未指定」三种语义。
 * <p>
 * 用于注解等 boolean 默认值无法区分「没设走全局」与「显式 false 覆盖全局」的场景。
 *
 * @author LiXin
 * @since 2026/12/30
 */
public enum TernaryBoolean {

    /** 显式开启。 */
    TRUE,

    /** 显式关闭。 */
    FALSE,

    /** 未指定，由调用方按全局默认或上下文决定。 */
    UNDEFINED
}
