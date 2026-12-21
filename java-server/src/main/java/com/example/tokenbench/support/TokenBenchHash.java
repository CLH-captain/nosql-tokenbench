package com.example.tokenbench.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** 业务模块共用的不可逆摘要工具；不会把验证码明文写入存储。 */
public final class TokenBenchHash {

    private TokenBenchHash() {
    }

    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte item : digest) {
                result.append(String.format("%02x", item & 0xff));
            }
            return result.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 摘要计算失败", ex);
        }
    }
}
