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

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock
    private TokenStoreRouter router;

    @Mock
    private TokenStore store;

    private TokenService service;
    private final AtomicReference<SessionRecord> saved = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        service = new TokenService(router, 7200);
    }

    private void configureRedisStore() {
        when(router.forBackend(BackendType.REDIS)).thenReturn(store);
        doAnswer(invocation -> {
            saved.set(invocation.getArgument(0));
            return null;
        }).when(store).save(any(SessionRecord.class));
        when(store.findByTokenHash(anyString())).thenAnswer(invocation -> Optional.ofNullable(saved.get()));
    }

    @Test
    void createsAndVerifiesTokenThroughSelectedBackend() {
        configureRedisStore();
        TokenService.CreatedToken created = service.createToken(10001, "test", BackendType.REDIS);

        TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

        assertTrue(result.valid());
        verify(router, times(2)).forBackend(BackendType.REDIS);
        verify(store).save(any(SessionRecord.class));
    }

    @Test
    void invalidSignatureDoesNotReadStorage() {
        TokenService.VerificationResult result = service.verifyToken("invalid.body", BackendType.REDIS);

        assertFalse(result.valid());
        verify(store, never()).findByTokenHash(anyString());
    }
}
