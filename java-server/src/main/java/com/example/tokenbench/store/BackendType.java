package com.example.tokenbench.store;

import java.util.Locale;

/** 可被实验请求显式选择的存储后端。 */
public enum BackendType {
    MYSQL,
    REDIS;

    public static BackendType parse(String value, BackendType fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("不支持的 backend: " + value + ", 只能是 mysql 或 redis", ex);
        }
    }

    public String wireValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
