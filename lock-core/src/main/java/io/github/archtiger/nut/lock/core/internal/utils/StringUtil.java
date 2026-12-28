package io.github.archtiger.nut.lock.core.internal.utils;

import net.openhft.hashing.LongTupleHashFunction;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Objects;

/**
 * 锁相关字符串参数的内部校验与压缩工具。
 *
 * @author LiXin
 * @date 2026/12/28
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
        Objects.requireNonNull(value, message);
        if (value.isBlank()) {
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
        Objects.requireNonNull(value, message);
        if (value.isEmpty()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    /**
     * 将字符串压缩为定长标识，内部采用 XXH3-128 哈希，输出 32 位小写十六进制串。
     *
     * @param value 待压缩字符串，按 UTF-8 编码参与计算
     * @return 定长压缩结果，该过程不可逆
     */
    public static String compress(String value) {
        Objects.requireNonNull(value, "value must not be null");
        long[] hash = XXH3_128.hashBytes(value.getBytes(StandardCharsets.UTF_8));
        byte[] bytes = ByteBuffer.allocate(16).putLong(hash[1]).putLong(hash[0]).array();
        return HEX.formatHex(bytes);
    }
}
