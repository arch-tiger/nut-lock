package io.github.archtiger.nut.lock.core.internal.utils;

import net.openhft.hashing.LongTupleHashFunction;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Objects;

/**
 * 锁相关字符串参数的内部校验与摘要工具。
 *
 * @author LiXin
 * @since 2026/12/28
 */
public final class StringUtil {
    private static final LongTupleHashFunction XXH3_128 = LongTupleHashFunction.xx128();
    private static final HexFormat HEX = HexFormat.of();

    private StringUtil() {
    }

    /**
     * 校验字符串非 null 且非空白并返回原值。
     *
     * @param value   待校验字符串
     * @param message 校验失败时的异常信息
     * @return 原字符串
     */
    public static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    /**
     * 校验字符串非 null 且非空并返回原值；空白字符串视为非空。
     *
     * @param value   待校验字符串
     * @param message 校验失败时的异常信息
     * @return 原字符串
     */
    public static String requireNonEmpty(String value, String message) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    /**
     * 校验锁命名空间非空白且不含路径分隔符，供规格与身份模型共用。
     */
    public static String requireNamespace(String namespace) {
        requireNonBlank(namespace, "namespace must not be blank");
        if (namespace.contains("/")) {
            throw new IllegalArgumentException("namespace must not contain '/'");
        }
        return namespace;
    }

    /**
     * 将字符串哈希为定长标识，内部采用 XXH3-128，输出 32 个小写十六进制字符（128 bit）。
     *
     * @param value 待哈希字符串，按 UTF-8 编码参与计算
     * @return 定长哈希摘要，该过程不可逆
     */
    public static String compress(String value) {
        Objects.requireNonNull(value, "value must not be null");
        long[] hash = XXH3_128.hashBytes(value.getBytes(StandardCharsets.UTF_8));
        byte[] bytes = ByteBuffer.allocate(16).putLong(hash[1]).putLong(hash[0]).array();
        return HEX.formatHex(bytes);
    }
}
