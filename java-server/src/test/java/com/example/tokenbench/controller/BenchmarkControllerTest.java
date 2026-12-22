package com.example.tokenbench.controller;

import com.example.tokenbench.service.RateLimitService;
import com.example.tokenbench.service.TokenService;
import com.example.tokenbench.service.VerificationCodeService;
import com.example.tokenbench.store.BackendType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BenchmarkControllerTest {

    @Mock
    private RateLimitService rateLimits;

    @Mock
    private VerificationCodeService verificationCodes;

    @Mock
    private TokenService tokenService;

    private BenchmarkController controller;

    @BeforeEach
    void setUp() {
        controller = new BenchmarkController(rateLimits, verificationCodes, tokenService, "redis");
    }

    @Test
    void preparesRenewalTokensWithBoundedTtlAndReturnsOnlyFixtureFields() {
        when(tokenService.normalizedRenewalRemainingTtlSeconds(600L)).thenReturn(600L);
        when(tokenService.prepareRenewalTokens(eq(10001L), eq("bench-renewal"), eq(BackendType.REDIS),
                eq(2), eq(600L))).thenReturn(List.of(
                new TokenService.CreatedToken("token-a", "session-a", 10001L,
                        1_700_000_000_000L, 1_700_000_600_000L, "redis"),
                new TokenService.CreatedToken("token-b", "session-b", 10001L,
                        1_700_000_000_000L, 1_700_000_600_000L, "redis")));

        Map<String, Object> response = controller.prepareRenewalSessions(Map.of(
                "backend", "redis", "count", 2, "remainingTtlSeconds", 600));

        assertEquals("redis", response.get("backend"));
        assertEquals(2, response.get("count"));
        assertEquals(600L, response.get("remainingTtlSeconds"));
        assertTrue(String.valueOf(response.get("tokens")).contains("token-a"));
    }
}
