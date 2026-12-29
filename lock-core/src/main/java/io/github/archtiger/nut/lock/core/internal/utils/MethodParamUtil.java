package io.github.archtiger.nut.lock.core.internal.utils;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

/**
 * 锁参数定位工具：按 {@code paramName} 从方法实参中解析锁参数对象。
 * 支持两种互斥的定位风格：纯数字（形参索引，无需 -parameters）与 Java 标识符（形参名，需 -parameters）。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public final class MethodParamUtil {

    private MethodParamUtil() {
    }

    /**
     * 按 {@code paramName} 定位锁参数：纯数字按形参索引取，否则按形参名匹配；格式非法时抛异常。
     *
     * @param paramName 锁参数定位表达式：纯数字索引或合法 Java 标识符
     * @param method    声明锁注解的方法
     * @param args      方法实参，与形参顺序一致
     * @return 锁参数对象，不为 null
     */
    public static Object resolve(String paramName, Method method, Object[] args) {
        StringUtil.requireNonBlank(paramName, "paramName must not be blank");
        if (isNumeric(paramName)) {
            return resolveByIndex(paramName, args);
        }
        if (!isJavaIdentifier(paramName)) {
            throw new IllegalArgumentException(
                    "paramName must be either a numeric index or a valid Java identifier: " + paramName);
        }
        return resolveByName(paramName, method, args);
    }

    /**
     * 判断同一方法的多个锁项是否混用索引与形参名风格；存在任一索引时，要求全部为索引。
     *
     * @param paramNames 同一方法各锁项的定位表达式
     */
    public static void checkStyleConsistency(String[] paramNames) {
        boolean anyIndex = false;
        boolean anyName = false;
        for (String name : paramNames) {
            if (isNumeric(name)) {
                anyIndex = true;
            } else {
                anyName = true;
            }
        }
        if (anyIndex && anyName) {
            throw new IllegalArgumentException(
                    "paramName style must be consistent: mixing numeric index and parameter name is not allowed");
        }
    }

    private static Object resolveByIndex(String paramName, Object[] args) {
        int index = Integer.parseInt(paramName);
        if (index < 0 || index >= args.length) {
            throw new IllegalArgumentException("param index out of bounds: " + paramName);
        }
        Object param = args[index];
        if (param == null) {
            throw new IllegalArgumentException("Lock param must not be null: " + paramName);
        }
        return param;
    }

    private static Object resolveByName(String paramName, Method method, Object[] args) {
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            Parameter parameter = parameters[i];
            if (!parameter.isNamePresent()) {
                throw new IllegalStateException("Method parameter names require -parameters: " + method);
            }
            if (paramName.equals(parameter.getName())) {
                Object param = args[i];
                if (param == null) {
                    throw new IllegalArgumentException("Lock param must not be null: " + paramName);
                }
                return param;
            }
        }
        throw new IllegalArgumentException("Cannot find parameter '" + paramName + "' on method " + method);
    }

    private static boolean isNumeric(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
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
}
