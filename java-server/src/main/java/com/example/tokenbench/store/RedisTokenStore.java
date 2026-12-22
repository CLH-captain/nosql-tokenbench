package com.example.tokenbench.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;

/** Redis 会话存储，使用 String + Sorted Set 保存会话和用户会话索引。 */
@Repository
public class RedisTokenStore implements TokenStore {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final String keyPrefix;

    public RedisTokenStore(
            StringRedisTemplate redis,
            ObjectMapper objectMapper,
            @Value("${storage.redis-key-prefix:ntb:v2:}") String keyPrefix) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.keyPrefix = keyPrefix;
    }

    @Override
    public void save(SessionRecord session) {
        String key = sessionKey(session.tokenHash());
        long ttlMs = Math.max(1L, session.expiresAt() - System.currentTimeMillis());
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(session), Duration.ofMillis(ttlMs));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Redis 会话序列化失败", ex);
        }
        String userSessionsKey = userSessionsKey(session.userId());
        redis.opsForZSet().add(userSessionsKey, session.sessionId(), session.expiresAt());
        // 索引不是查询主链路，但也不能无限期堆积已经过期的会话 ID。
        redis.expire(userSessionsKey, Duration.ofMillis(ttlMs));
    }

    @Override
    public Optional<SessionRecord> findByTokenHash(String tokenHash) {
        String value = redis.opsForValue().get(sessionKey(tokenHash));
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(value, SessionRecord.class));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Redis 会话反序列化失败", ex);
        }
    }

    @Override
    public boolean renew(SessionRecord session, long newExpiresAt, long lastSeenAt) {
        long ttlMs = newExpiresAt - System.currentTimeMillis();
        if (ttlMs <= 0) {
            return false;
        }
        SessionRecord updatedSession = new SessionRecord(
                session.sessionId(),
                session.tokenHash(),
                session.userId(),
                session.device(),
                session.issuedAt(),
                newExpiresAt,
                lastSeenAt,
                false);
        String key = sessionKey(session.tokenHash());
        try {
            String json = objectMapper.writeValueAsString(updatedSession);
            Boolean updated = redis.opsForValue().setIfPresent(key, json, Duration.ofMillis(ttlMs));
            if (!Boolean.TRUE.equals(updated)) {
                return false;
            }
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Redis 会话续期序列化失败", ex);
        }
        String userSessionsKey = userSessionsKey(session.userId());
        redis.opsForZSet().add(userSessionsKey, session.sessionId(), newExpiresAt);
        redis.expire(userSessionsKey, Duration.ofMillis(ttlMs));
        return true;
    }

    @Override
    public void revoke(String tokenHash) {
        Optional<SessionRecord> existing = findByTokenHash(tokenHash);
        existing.ifPresent(session -> redis.opsForZSet().remove(userSessionsKey(session.userId()), session.sessionId()));
        redis.delete(sessionKey(tokenHash));
    }

    @Override
    public String backend() {
        return BackendType.REDIS.wireValue();
    }

    private String sessionKey(String tokenHash) {
        return keyPrefix + "session:" + tokenHash;
    }

    private String userSessionsKey(long userId) {
        return keyPrefix + "user_sessions:" + userId;
    }
}
