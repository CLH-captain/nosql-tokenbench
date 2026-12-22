package com.example.tokenbench.store;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenStoreRenewalTest {

    private static final SessionRecord SESSION = new SessionRecord(
            "session-1", "hash-1", 10001L, "bench", 1_700_000_000_000L,
            1_700_000_006_000L, null, false);

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> values;

    @Mock
    private ZSetOperations<String, String> zsets;

    @Test
    void mysqlRenewalReturnsFalseWhenConditionalUpdateTouchesNoRow() {
        MysqlTokenStore store = new MysqlTokenStore(jdbc);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);

        boolean renewed = store.renew(SESSION, 1_700_000_007_000L, 1_700_000_001_000L);

        assertFalse(renewed);
        verify(jdbc).update(contains("revoked_at IS NULL"), any(Object[].class));
    }

    @Test
    void mysqlRenewalReturnsTrueOnlyWhenConditionalUpdateTouchesOneRow() {
        MysqlTokenStore store = new MysqlTokenStore(jdbc);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        boolean renewed = store.renew(SESSION, 1_700_000_007_000L, 1_700_000_001_000L);

        assertTrue(renewed);
    }

    @Test
    void redisRenewalDoesNotRecreateADeletedKey() {
        RedisTokenStore store = new RedisTokenStore(redis, new ObjectMapper(), "ntb:v2:");
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfPresent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        boolean renewed = store.renew(SESSION, System.currentTimeMillis() + 7_000L, System.currentTimeMillis());

        assertFalse(renewed);
    }

    @Test
    void redisRenewalWritesUpdatedJsonAndRefreshesIndex() throws Exception {
        RedisTokenStore store = new RedisTokenStore(redis, new ObjectMapper(), "ntb:v2:");
        when(redis.opsForValue()).thenReturn(values);
        when(redis.opsForZSet()).thenReturn(zsets);
        when(values.setIfPresent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        long newExpiresAt = System.currentTimeMillis() + 7_000L;
        long lastSeenAt = System.currentTimeMillis();

        boolean renewed = store.renew(SESSION, newExpiresAt, lastSeenAt);

        assertTrue(renewed);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(values).setIfPresent(anyString(), json.capture(), any(Duration.class));
        SessionRecord updated = new ObjectMapper().readValue(json.getValue(), SessionRecord.class);
        assertEquals(newExpiresAt, updated.expiresAt());
        assertEquals(lastSeenAt, updated.lastSeenAt());
        assertFalse(updated.revoked());
        verify(zsets).add("ntb:v2:user_sessions:10001", "session-1", newExpiresAt);
        verify(redis).expire(eq("ntb:v2:user_sessions:10001"), any(Duration.class));
    }
}
