package com.example.tokenbench.service;

import com.example.tokenbench.store.BackendType;
import com.example.tokenbench.support.TokenBenchHash;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/** 验证码业务：Redis 展示 TTL 优势，MySQL 保留可追溯的 used_at 记录。 */
@Service
public class VerificationCodeService {

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final String keyPrefix;
    private final long ttlSeconds;

    public VerificationCodeService(
            JdbcTemplate jdbc,
            StringRedisTemplate redis,
            @Value("${storage.redis-key-prefix:ntb:v2:}") String keyPrefix,
            @Value("${storage.verification-code-ttl-seconds:300}") long ttlSeconds) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.keyPrefix = keyPrefix;
        this.ttlSeconds = ttlSeconds;
    }

    public IssuedCode issue(long userId, String scene, BackendType backend) {
        String normalizedScene = normalizeScene(scene);
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
        long now = System.currentTimeMillis();
        long expiresAt = now + ttlSeconds * 1000L;
        String hash = TokenBenchHash.sha256(code);
        if (backend == BackendType.REDIS) {
            redis.opsForValue().set(key(normalizedScene, userId), hash, Duration.ofSeconds(ttlSeconds));
        } else {
            jdbc.update("INSERT INTO tb_verification_code "
                            + "(user_id, scene, code_hash, expires_at) VALUES (?, ?, ?, ?)",
                    userId, normalizedScene, hash, new Timestamp(expiresAt));
        }
        return new IssuedCode(code, userId, normalizedScene, backend.wireValue(), expiresAt, ttlSeconds);
    }

    public VerificationResult verify(long userId, String scene, String code, BackendType backend) {
        String normalizedScene = normalizeScene(scene);
        if (code == null || code.isBlank()) {
            return new VerificationResult(false, backend.wireValue(), 0L);
        }
        String hash = TokenBenchHash.sha256(code.trim());
        if (backend == BackendType.REDIS) {
            String stored = redis.opsForValue().get(key(normalizedScene, userId));
            boolean valid = hash.equals(stored);
            if (valid) {
                redis.delete(key(normalizedScene, userId));
            }
            return new VerificationResult(valid, backend.wireValue(), valid ? 1L : 0L);
        }

        List<CodeRow> rows = jdbc.query(
                "SELECT id, code_hash, expires_at, used_at FROM tb_verification_code "
                        + "WHERE user_id = ? AND scene = ? ORDER BY id DESC LIMIT 1",
                (rs, rowNum) -> new CodeRow(
                        rs.getLong("id"),
                        rs.getString("code_hash"),
                        rs.getTimestamp("expires_at").getTime(),
                        rs.getTimestamp("used_at") != null),
                userId, normalizedScene);
        Optional<CodeRow> latest = rows.stream().findFirst();
        if (latest.isEmpty()) {
            return new VerificationResult(false, backend.wireValue(), 0L);
        }
        CodeRow row = latest.get();
        boolean valid = !row.used() && row.expiresAt() > System.currentTimeMillis() && hash.equals(row.hash());
        if (valid) {
            jdbc.update("UPDATE tb_verification_code SET used_at = CURRENT_TIMESTAMP(3) WHERE id = ?", row.id());
        }
        return new VerificationResult(valid, backend.wireValue(), valid ? 1L : 0L);
    }

    private String key(String scene, long userId) {
        return keyPrefix + "verify:" + scene + ":" + userId;
    }

    private String normalizeScene(String scene) {
        if (scene == null || scene.isBlank()) {
            return "login";
        }
        return scene.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    public record IssuedCode(String demoCode, long userId, String scene, String backend,
                             long expiresAt, long ttlSeconds) {
    }

    public record VerificationResult(boolean valid, String backend, long consumed) {
    }

    private record CodeRow(long id, String hash, long expiresAt, boolean used) {
    }
}
