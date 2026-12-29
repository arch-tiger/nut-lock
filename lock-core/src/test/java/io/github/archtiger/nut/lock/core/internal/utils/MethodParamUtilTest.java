package io.github.archtiger.nut.lock.core.internal.utils;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * MethodParamUtil 的批量格式校验与实参取值测试。
 *
 * @author LiXin
 * @since 2026/12/29
 */
class MethodParamUtilTest {

    private static Method method(String name, Class<?>... paramTypes) throws NoSuchMethodException {
        return Target.class.getDeclaredMethod(name, paramTypes);
    }

    @Test
    void 纯数字索引取对应实参() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        List<Object> result = MethodParamUtil.resolveAll(List.of("0", "1"), method, new Object[]{"cmd", "order"});
        assertThat(result).containsExactly("cmd", "order");
    }

    @Test
    void 形参名匹配取对应实参() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        List<Object> result = MethodParamUtil.resolveAll(List.of("first", "second"), method, new Object[]{"cmd", "order"});
        assertThat(result).containsExactly("cmd", "order");
    }

    @Test
    void paramName为空白时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("  "), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");
    }

    @Test
    void paramName格式非法时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("#abc"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Java identifier");
    }

    @Test
    void 索引越界时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("5"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of bounds");
    }

    @Test
    void 索引对应实参为null时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("0"), method, new Object[]{null, "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be null");
    }

    @Test
    void 形参名对应实参为null时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("first"), method, new Object[]{null, "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be null");
    }

    @Test
    void 形参名不存在时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("notExist"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot find parameter");
    }

    @Test
    void 定位模式混用时抛错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("0", "second"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mixed");
    }

    @Test
    void 超长数字索引报越界() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("99999999999999999999"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of bounds");
    }

    @Test
    void 全角数字报格式非法() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolveAll(List.of("０"), method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Java identifier");
    }

    private static final class Target {
        void twoParams(String first, String second) {
        }
    }
}
