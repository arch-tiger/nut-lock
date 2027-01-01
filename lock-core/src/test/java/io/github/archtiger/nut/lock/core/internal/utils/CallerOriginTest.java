package io.github.archtiger.nut.lock.core.internal.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 调用点采集工具的来源定位与格式校验测试。
 *
 * @author LiXin
 * @since 2027/01/01
 */
class CallerOriginTest {

    static final class Helper {
        static String capture() {
            return CallerOrigin.of(Helper.class);
        }
    }

    static final class ReflectiveEntry {
        static String capture() {
            return CallerOrigin.of(ReflectiveEntry.class);
        }
    }

    @Test
    @DisplayName("无忽略类时定位到直接调用点")
    void locatesDirectCallerWithoutIgnoredClasses() {
        assertThat(CallerOrigin.of())
                .contains(CallerOriginTest.class.getName())
                .contains("locatesDirectCallerWithoutIgnoredClasses")
                .doesNotContain("CallerOrigin.of(");
    }

    @Test
    @DisplayName("来源格式为类方法文件与行号")
    void formatsOriginAsClassMethodFileAndLine() {
        assertThat(CallerOrigin.of())
                .matches(".*\\.formatsOriginAsClassMethodFileAndLine\\(CallerOriginTest\\.java:[1-9]\\d*\\)");
    }

    @Test
    @DisplayName("忽略指定类后上溯到上一层调用点")
    void walksUpToCallerAfterIgnoringClass() {
        assertThat(Helper.capture())
                .matches(".*CallerOriginTest\\.walksUpToCallerAfterIgnoringClass\\(CallerOriginTest\\.java:[1-9]\\d*\\)");
    }

    @Test
    @DisplayName("反射调用不返回隐藏反射帧")
    void excludesHiddenReflectionFrames() throws Exception {
        Method method = ReflectiveEntry.class.getDeclaredMethod("capture");
        method.setAccessible(true);
        assertThat((String) method.invoke(null))
                .doesNotContain("jdk.internal.reflect")
                .contains(CallerOriginTest.class.getName())
                .contains("excludesHiddenReflectionFrames");
    }
}
