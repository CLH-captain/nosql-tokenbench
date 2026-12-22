package com.example.tokenbench.service;

import com.example.tokenbench.store.BackendType;
import com.example.tokenbench.store.SessionRecord;
import com.example.tokenbench.store.TokenStore;
import com.example.tokenbench.store.TokenStoreRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    private static final long NOW = 1_700_000_000_000L;

    @Mock
    private TokenStoreRouter router;

    @Mock
    private TokenStore store;

    private TokenService service;
    private final AtomicReference<SessionRecord> saved = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);
        service = new TokenService(router, 7200, 86400, 0.20, clock);
    }

    private void configureStore() {
        when(router.forBackend(BackendType.REDIS)).thenReturn(store);
        doAnswer(invocation -> {
            saved.set(invocation.getArgument(0));
            return null;
        }).when(store).save(any(SessionRecord.class));
        when(store.findByTokenHash(anyString())).thenAnswer(invocation -> Optional.ofNullable(saved.get()));
    }

    @Test
    void createsAndVerifiesTokenOutsideRenewalThreshold() {
        TokenService.CreatedToken created = createTokenWithSession(2_000_000L);

        TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

        assertTrue(result.valid());
        assertFalse(result.renewed());
        assertEquals(TokenService.RenewalStatus.NOT_NEEDED, result.renewalStatus());
        verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
    }

    @Test
    void nearExpirySessionRenewsWithoutPassingIdleLifetime() {
        TokenService.CreatedToken created = createTokenWithSession(1_000L);
        when(store.renew(any(SessionRecord.class), anyLong(), anyLong())).thenReturn(true);

        TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

        assertTrue(result.valid());
        assertTrue(result.renewed());
        assertEquals(TokenService.RenewalStatus.RENEWED, result.renewalStatus());
        assertEquals(7_200_000L, result.expiresAt() - NOW);
        verify(store).renew(any(SessionRecord.class), eq(result.expiresAt()), eq(NOW));
    }

    @Test
    void absoluteLifetimePreventsFurtherRenewal() {
        TokenService.CreatedToken created = createTokenWithSession(1_000L, 86_400_000L, false);

        TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

        assertTrue(result.valid());
        assertFalse(result.renewed());
        assertEquals(TokenService.RenewalStatus.MAX_LIFETIME_REACHED, result.renewalStatus());
        verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
    }

    @Test
    void revokedAndExpiredSessionsNeverRenew() {
        TokenService.CreatedToken revoked = createTokenWithSession(1_000L, 0L, true);
        assertFalse(service.verifyToken(revoked.token(), BackendType.REDIS).valid());

        TokenService.CreatedToken expired = createTokenWithSession(-1L);
        assertFalse(service.verifyToken(expired.token(), BackendType.REDIS).valid());

        verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
    }

    @Test
    void renewalFailureKeepsAuthenticationValidAndReportsFailure() {
        TokenService.CreatedToken created = createTokenWithSession(1_000L);
        when(store.renew(any(SessionRecord.class), anyLong(), anyLong())).thenReturn(false);

        TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

        assertTrue(result.valid());
        assertFalse(result.renewed());
        assertEquals(TokenService.RenewalStatus.RENEWAL_FAILED, result.renewalStatus());
        assertEquals(1_700_000_001_000L, result.expiresAt());
    }

    @Test
    void invalidSignatureDoesNotReadOrRenewStorage() {
        TokenService.VerificationResult result = service.verifyToken("invalid.body", BackendType.REDIS);

        assertFalse(result.valid());
        verify(store, never()).findByTokenHash(anyString());
        verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
    }

    private TokenService.CreatedToken createTokenWithSession(long remainingMs) {
        return createTokenWithSession(remainingMs, 0L, false);
    }

    private TokenService.CreatedToken createTokenWithSession(long remainingMs, long ageMs, boolean revoked) {
        configureStore();
        TokenService.CreatedToken created = service.createToken(10001L, "test", BackendType.REDIS);
        SessionRecord original = saved.get();
        saved.set(new SessionRecord(
                original.sessionId(),
                original.tokenHash(),
                original.userId(),
                original.device(),
                NOW - ageMs,
                NOW + remainingMs,
                null,
                revoked));
        return created;
    }
}
