package io.github.archtiger.nut.lock.core.internal.utils;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;

/**
 * 方法实参定位工具：按 {@code paramNames} 一次性从方法实参中取出锁参数对象。
 * <p>
 * 同一方法的所有定位表达式必须同为纯 ASCII 数字索引（如 {@code "0"}，不依赖编译形参名）或同为普通 Java 标识符（按形参名匹配，需 {@code -parameters}），禁止混用。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public final class MethodParamUtil {

    private MethodParamUtil() {
    }

    /**
     * 按 {@code paramNames} 一次性从 {@code args} 中取锁参数对象；格式不合法、索引越界、形参名缺失、定位模式混用或实参为 null 时抛异常。
     *
     * @param paramNames 锁参数定位表达式列表，顺序与 {@code method} 上的锁项声明一致，仅允许纯数字索引或普通 Java 标识符
     * @param method     声明锁的方法
     * @param args       方法实参，与形参顺序一致
     * @return 与 {@code paramNames} 顺序一致的非 null 锁参数对象列表
     */
    public static List<Object> resolveAll(List<String> paramNames, Method method, Object[] args) {
        for (String paramName : paramNames) {
            StringUtil.requireNonBlank(paramName, "paramName must not be blank");
        }
        Mode mode = resolveMode(paramNames, method);
        return mode == Mode.INDEX
                ? resolveAllByIndex(paramNames, method, args)
                : resolveAllByName(paramNames, method, args);
    }

    /**
     * 判定本批定位表达式的统一模式：纯数字归索引、普通标识符归形参名；两者并存时抛错。
     *
     * @param paramNames 锁参数定位表达式列表
     * @param method     声明锁的方法，仅用于在混用异常中标注定位
     * @return 本批统一的定位模式
     */
    private static Mode resolveMode(List<String> paramNames, Method method) {
        boolean hasIndex = false;
        boolean hasName = false;
        for (String paramName : paramNames) {
            if (isNumeric(paramName)) {
                hasIndex = true;
            } else {
                if (!isJavaIdentifier(paramName)) {
                    throw new IllegalArgumentException("paramName must be either a numeric index or a valid Java identifier: " + paramName);
                }
                hasName = true;
            }
        }
        if (hasIndex && hasName) {
            throw new IllegalStateException("paramNames on the same method must be all numeric indices or all parameter names, got mixed: " + method);
        }
        return hasIndex ? Mode.INDEX : Mode.NAME;
    }

    /**
     * 按纯数字索引批量取值：逐个判越界与实参非 null。
     *
     * @param paramNames 纯数字索引列表
     * @param method     声明锁的方法
     * @param args       方法实参，与形参顺序一致
     * @return 与 {@code paramNames} 顺序一致的非 null 实参列表
     */
    private static List<Object> resolveAllByIndex(List<String> paramNames, Method method, Object[] args) {
        int parameterCount = method.getParameterCount();
        List<Object> values = new ArrayList<>(paramNames.size());
        for (String paramName : paramNames) {
            int index = parseIndex(paramName, parameterCount);
            if (index < 0) {
                throw new IllegalArgumentException("Parameter index out of bounds: " + paramName
                        + " on method " + method + " (parameter count " + parameterCount + ")");
            }
            Object param = args[index];
            if (param == null) {
                throw new IllegalArgumentException("Lock param must not be null: " + paramName);
            }
            values.add(param);
        }
        return values;
    }

    /**
     * 按形参名批量取值：先确认编译期保留形参名，再逐个判名称存在与实参非 null。
     *
     * @param paramNames 形参名列表
     * @param method     声明锁的方法
     * @param args       方法实参，与形参顺序一致
     * @return 与 {@code paramNames} 顺序一致的非 null 实参列表
     */
    private static List<Object> resolveAllByName(List<String> paramNames, Method method, Object[] args) {
        Parameter[] parameters = method.getParameters();
        for (Parameter parameter : parameters) {
            if (!parameter.isNamePresent()) {
                throw new IllegalStateException("Method parameter names require -parameters: " + method);
            }
        }
        List<Object> values = new ArrayList<>(paramNames.size());
        for (String paramName : paramNames) {
            Integer index = null;
            for (int i = 0; i < parameters.length; i++) {
                if (paramName.equals(parameters[i].getName())) {
                    index = i;
                    break;
                }
            }
            if (index == null) {
                throw new IllegalArgumentException("Cannot find parameter '" + paramName + "' on method " + method);
            }
            Object param = args[index];
            if (param == null) {
                throw new IllegalArgumentException("Lock param must not be null: " + paramName);
            }
            values.add(param);
        }
        return values;
    }

    /**
     * 将纯 ASCII 数字转为形参下标；达到或超过形参数时返回 -1，避免超长数字触发数值解析异常。
     */
    private static int parseIndex(String value, int parameterCount) {
        int index = 0;
        for (int i = 0; i < value.length(); i++) {
            index = index * 10 + (value.charAt(i) - '0');
            if (index >= parameterCount) {
                return -1;
            }
        }
        return index;
    }

    private static boolean isNumeric(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static boolean isJavaIdentifier(String value) {
        if (value.isEmpty() || !Character.isJavaIdentifierStart(value.charAt(0))) {
            return false;
        }
        for (int i = 1; i < value.length(); i++) {
            if (!Character.isJavaIdentifierPart(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private enum Mode {
        INDEX, NAME
    }
}
