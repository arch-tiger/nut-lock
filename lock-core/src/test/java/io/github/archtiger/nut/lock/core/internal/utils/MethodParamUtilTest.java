package io.github.archtiger.nut.lock.core.internal.utils;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * MethodParamUtil 的格式校验与实参取值测试。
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
        Object result = MethodParamUtil.resolve("1", method, new Object[]{"cmd", "order"});
        assertThat(result).isEqualTo("order");
    }

    @Test
    void 形参名匹配取对应实参() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        Object result = MethodParamUtil.resolve("second", method, new Object[]{"cmd", "order"});
        assertThat(result).isEqualTo("order");
    }

    @Test
    void paramName为空白时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("  ", method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");
    }

    @Test
    void paramName格式非法时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("#abc", method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Java identifier");
    }

    @Test
    void 索引越界时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("5", method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of bounds");
    }

    @Test
    void 索引对应实参为null时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("0", method, new Object[]{null, "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be null");
    }

    @Test
    void 形参名对应实参为null时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("first", method, new Object[]{null, "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be null");
    }

    @Test
    void 形参名不存在时报错() throws NoSuchMethodException {
        Method method = method("twoParams", String.class, String.class);
        assertThatThrownBy(() -> MethodParamUtil.resolve("notExist", method, new Object[]{"cmd", "order"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot find parameter");
    }

    private static final class Target {
        void twoParams(String first, String second) {
        }
    }
}
