package com.example.tokenbench.service;

import com.example.tokenbench.store.BackendType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;

/** 固定窗口限流：Redis 走原子计数，MySQL 走可追溯窗口表。 */
@Service
public class RateLimitService {

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final String keyPrefix;

    public RateLimitService(
            JdbcTemplate jdbc,
            StringRedisTemplate redis,
            @Value("${storage.redis-key-prefix:ntb:v2:}") String keyPrefix) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.keyPrefix = keyPrefix;
    }

    public Decision check(String subjectKey, String route, int limit, int windowSeconds, BackendType backend) {
        String subject = normalize(subjectKey, "demo-user");
        String normalizedRoute = normalize(route, "auth");
        int safeLimit = Math.max(1, Math.min(limit, 1_000_000));
        int safeWindow = Math.max(1, Math.min(windowSeconds, 3600));
        long now = System.currentTimeMillis();
        long windowStartMs = now - (now % (safeWindow * 1000L));
        long resetAt = windowStartMs + safeWindow * 1000L;

        if (backend == BackendType.REDIS) {
            String key = key(normalizedRoute, subject);
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, java.time.Duration.ofSeconds(safeWindow));
            }
            long current = count == null ? 0L : count;
            return decision(current, safeLimit, resetAt, backend);
        }

        Timestamp windowStart = Timestamp.from(Instant.ofEpochMilli(windowStartMs));
        jdbc.update("INSERT INTO tb_rate_limit_event "
                        + "(subject_key, route, window_start, request_count, blocked_count) "
                        + "VALUES (?, ?, ?, 1, 0) "
                        + "ON DUPLICATE KEY UPDATE request_count = request_count + 1",
                subject, normalizedRoute, windowStart);
        Integer requestCount = jdbc.queryForObject(
                "SELECT request_count FROM tb_rate_limit_event "
                        + "WHERE subject_key = ? AND route = ? AND window_start = ?",
                Integer.class, subject, normalizedRoute, windowStart);
        long current = requestCount == null ? 0L : requestCount;
        Decision result = decision(current, safeLimit, resetAt, backend);
        if (!result.allowed()) {
            jdbc.update("UPDATE tb_rate_limit_event SET blocked_count = blocked_count + 1 "
                            + "WHERE subject_key = ? AND route = ? AND window_start = ?",
                    subject, normalizedRoute, windowStart);
        }
        return result;
    }

    private Decision decision(long count, int limit, long resetAt, BackendType backend) {
        boolean allowed = count <= limit;
        return new Decision(allowed, count, Math.max(0L, limit - count), resetAt, backend.wireValue());
    }

    private String key(String route, String subject) {
        return keyPrefix + "rate:" + route + ":" + subject;
    }

    private String normalize(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().replaceAll("[^a-zA-Z0-9._:-]", "_");
    }

    public record Decision(boolean allowed, long count, long remaining, long resetAt, String backend) {
    }
}
