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
class CallerOriginUtilTest {

    static final class Helper {
        static String capture() {
            return CallerOriginUtil.of(Helper.class);
        }
    }

    static final class ReflectiveEntry {
        static String capture() {
            return CallerOriginUtil.of(ReflectiveEntry.class);
        }
    }

    @Test
    @DisplayName("无忽略类时定位到直接调用点")
    void locatesDirectCallerWithoutIgnoredClasses() {
        assertThat(CallerOriginUtil.of())
                .contains(CallerOriginUtilTest.class.getName())
                .contains("locatesDirectCallerWithoutIgnoredClasses")
                .doesNotContain("CallerOriginUtil.of(");
    }

    @Test
    @DisplayName("来源格式为类方法文件与行号")
    void formatsOriginAsClassMethodFileAndLine() {
        assertThat(CallerOriginUtil.of())
                .matches(".*\\.formatsOriginAsClassMethodFileAndLine\\(CallerOriginUtilTest\\.java:[1-9]\\d*\\)");
    }

    @Test
    @DisplayName("忽略指定类后上溯到上一层调用点")
    void walksUpToCallerAfterIgnoringClass() {
        assertThat(Helper.capture())
                .matches(".*CallerOriginUtilTest\\.walksUpToCallerAfterIgnoringClass\\(CallerOriginUtilTest\\.java:[1-9]\\d*\\)");
    }

    @Test
    @DisplayName("反射调用不返回隐藏反射帧")
    void excludesHiddenReflectionFrames() throws Exception {
        Method method = ReflectiveEntry.class.getDeclaredMethod("capture");
        method.setAccessible(true);
        assertThat((String) method.invoke(null))
                .doesNotContain("jdk.internal.reflect")
                .contains(CallerOriginUtilTest.class.getName())
                .contains("excludesHiddenReflectionFrames");
    }
}
