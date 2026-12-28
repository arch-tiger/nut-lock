package io.github.archtiger.nut.lock.core.internal.utils;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

/**
 * 方法实参定位工具：按 {@code paramName} 从方法实参中取出锁参数对象。
 * <p>
 * 仅支持两种格式：纯数字（如 {@code "0"}）按形参索引取（不依赖编译形参名），或普通 Java 标识符按形参名匹配（需 {@code -parameters}）。
 *
 * @author LiXin
 * @since 2026/12/29
 */
public final class MethodParamUtil {

    private MethodParamUtil() {
    }

    /**
     * 按 {@code paramName} 从 {@code args} 中取锁参数对象；格式不合法、索引越界、形参名缺失或实参为 null 时抛异常。
     *
     * @param paramName 锁参数定位表达式，仅允许纯数字索引或普通 Java 标识符
     * @param method    声明锁的方法
     * @param args      方法实参，与形参顺序一致
     * @return 非 null 的锁参数对象
     */
    public static Object resolve(String paramName, Method method, Object[] args) {
        StringUtil.requireNonBlank(paramName, "paramName must not be blank");
        if (isNumeric(paramName)) {
            return resolveByIndex(Integer.parseInt(paramName), method, args, paramName);
        }
        if (!isJavaIdentifier(paramName)) {
            throw new IllegalArgumentException("paramName must be either a numeric index or a valid Java identifier: " + paramName);
        }
        return resolveByName(paramName, method, args);
    }

    private static boolean isNumeric(String value) {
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

    private static Object resolveByIndex(int index, Method method, Object[] args, String paramName) {
        if (index < 0 || index >= method.getParameterCount()) {
            throw new IllegalArgumentException("Parameter index out of bounds: " + paramName
                    + " on method " + method + " (parameter count " + method.getParameterCount() + ")");
        }
        Object param = args[index];
        if (param == null) {
            throw new IllegalArgumentException("Lock param must not be null: " + paramName);
        }
        return param;
    }

    private static Object resolveByName(String paramName, Method method, Object[] args) {
        Parameter[] parameters = method.getParameters();
        for (Parameter parameter : parameters) {
            if (!parameter.isNamePresent()) {
                throw new IllegalStateException("Method parameter names require -parameters: " + method);
            }
        }
        for (int i = 0; i < parameters.length; i++) {
            if (paramName.equals(parameters[i].getName())) {
                Object param = args[i];
                if (param == null) {
                    throw new IllegalArgumentException("Lock param must not be null: " + paramName);
                }
                return param;
            }
        }
        throw new IllegalArgumentException("Cannot find parameter '" + paramName + "' on method " + method);
    }
}
