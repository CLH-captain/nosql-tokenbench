package com.example.tokenbench.service;

import com.example.tokenbench.store.BackendType;
import com.example.tokenbench.store.SessionRecord;
import com.example.tokenbench.store.TokenStoreRouter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Token 生成与安全校验：两个后端共用同一套 HMAC + hash + storage lookup 链路。 */
@Service
public class TokenService {

    private static final byte[] SECRET = "bench-secret-key-2026".getBytes(StandardCharsets.UTF_8);

    private final TokenStoreRouter storeRouter;
    private final SecureRandom random = new SecureRandom();
    private final long idleTtlMs;
    private final long maxLifetimeMs;
    private final long renewalThresholdMs;
    private final Clock clock;

    @Autowired
    public TokenService(
            TokenStoreRouter storeRouter,
            @Value("${storage.session-ttl-seconds:7200}") long ttlSeconds,
            @Value("${storage.session-max-lifetime-seconds:86400}") long maxLifetimeSeconds,
            @Value("${storage.renewal-threshold-ratio:0.20}") double renewalThresholdRatio) {
        this(storeRouter, ttlSeconds, maxLifetimeSeconds, renewalThresholdRatio, Clock.systemUTC());
    }

    public TokenService(TokenStoreRouter storeRouter, long ttlSeconds) {
        this(storeRouter, ttlSeconds, 86400L, 0.20, Clock.systemUTC());
    }

    TokenService(TokenStoreRouter storeRouter, long ttlSeconds, long maxLifetimeSeconds,
                 double renewalThresholdRatio, Clock clock) {
        this.storeRouter = storeRouter;
        this.idleTtlMs = Math.max(1L, ttlSeconds) * 1000L;
        this.maxLifetimeMs = Math.max(1L, maxLifetimeSeconds) * 1000L;
        double safeRatio = Math.max(0.0, Math.min(1.0, renewalThresholdRatio));
        this.renewalThresholdMs = Math.round(this.idleTtlMs * safeRatio);
        this.clock = clock;
    }

    public CreatedToken createToken(long userId, String device, BackendType backend) {
        long now = clock.millis();
        return createTokenAt(userId, device, backend, now, now + idleTtlMs);
    }

    /** 为本机 benchmark 准备临近过期的合法会话，不进入正式统计。 */
    public List<CreatedToken> prepareRenewalTokens(long userId, String device, BackendType backend,
                                                   int count, long remainingTtlSeconds) {
        int safeCount = Math.max(1, Math.min(100_000, count));
        long safeRemainingSeconds = normalizedRenewalRemainingTtlSeconds(remainingTtlSeconds);
        long now = clock.millis();
        long expiresAt = now + safeRemainingSeconds * 1000L;
        List<CreatedToken> tokens = new ArrayList<>(safeCount);
        for (int index = 0; index < safeCount; index++) {
            tokens.add(createTokenAt(userId, device, backend, now, expiresAt));
        }
        return tokens;
    }

    public long normalizedRenewalRemainingTtlSeconds(long requestedSeconds) {
        long maxSeconds = Math.max(1L, renewalThresholdMs / 1000L);
        return Math.max(1L, Math.min(maxSeconds, requestedSeconds));
    }

    private CreatedToken createTokenAt(long userId, String device, BackendType backend,
                                       long now, long expiresAt) {
        String payload = userId + ":" + random.nextLong() + ":" + now;
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = hmacSha256(body);
        String token = body + "." + signature;
        String sessionId = UUID.randomUUID().toString();

        SessionRecord session = new SessionRecord(
                sessionId,
                sha256(token),
                userId,
                device == null || device.isBlank() ? "web" : device,
                now,
                expiresAt,
                null,
                false);
        storeRouter.forBackend(backend).save(session);
        return new CreatedToken(token, sessionId, userId, now, expiresAt, backend.wireValue());
    }

    public VerificationResult verifyToken(String token, BackendType backend) {
        long started = System.nanoTime();
        if (token == null || token.isBlank() || !hasValidSignature(token)) {
            return VerificationResult.invalid(elapsedMs(started), backend.wireValue());
        }

        String tokenHash = sha256(token);
        var store = storeRouter.forBackend(backend);
        Optional<SessionRecord> session = store.findByTokenHash(tokenHash);
        if (session.isEmpty()) {
            return VerificationResult.invalid(elapsedMs(started), backend.wireValue());
        }

        SessionRecord value = session.get();
        long now = clock.millis();
        if (value.revoked() || value.expiresAt() <= now) {
            return VerificationResult.invalid(elapsedMs(started), backend.wireValue());
        }

        long absoluteExpiry = value.issuedAt() + maxLifetimeMs;
        if (absoluteExpiry <= now) {
            return VerificationResult.valid(value, value.expiresAt(), elapsedMs(started), 0.0,
                    false, RenewalStatus.MAX_LIFETIME_REACHED, backend.wireValue());
        }

        long remainingMs = value.expiresAt() - now;
        if (remainingMs > renewalThresholdMs) {
            return VerificationResult.valid(value, value.expiresAt(), elapsedMs(started), 0.0,
                    false, RenewalStatus.NOT_NEEDED, backend.wireValue());
        }

        long newExpiresAt = Math.min(now + idleTtlMs, absoluteExpiry);
        if (newExpiresAt <= value.expiresAt()) {
            return VerificationResult.valid(value, value.expiresAt(), elapsedMs(started), 0.0,
                    false, RenewalStatus.MAX_LIFETIME_REACHED, backend.wireValue());
        }

        long renewalStarted = System.nanoTime();
        try {
            boolean renewed = store.renew(value, newExpiresAt, now);
            double renewalMs = elapsedMs(renewalStarted);
            return VerificationResult.valid(value, renewed ? newExpiresAt : value.expiresAt(),
                    elapsedMs(started), renewalMs, renewed,
                    renewed ? RenewalStatus.RENEWED : RenewalStatus.RENEWAL_FAILED,
                    backend.wireValue());
        } catch (RuntimeException ignored) {
            return VerificationResult.valid(value, value.expiresAt(), elapsedMs(started),
                    elapsedMs(renewalStarted), false, RenewalStatus.RENEWAL_FAILED,
                    backend.wireValue());
        }
    }

    public void revokeToken(String token, BackendType backend) {
        if (token == null || token.isBlank() || !hasValidSignature(token)) {
            return;
        }
        storeRouter.forBackend(backend).revoke(sha256(token));
    }

    private boolean hasValidSignature(String token) {
        int separator = token.lastIndexOf('.');
        if (separator <= 0 || separator == token.length() - 1) {
            return false;
        }
        String body = token.substring(0, separator);
        String received = token.substring(separator + 1);
        String expected = hmacSha256(body);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                received.getBytes(StandardCharsets.UTF_8));
    }

    private static double elapsedMs(long started) {
        return Math.round((System.nanoTime() - started) / 10_000.0) / 100.0;
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte item : digest) {
                result.append(String.format("%02x", item & 0xff));
            }
            return result.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Token hash 计算失败", ex);
        }
    }

    private static String hmacSha256(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Token HMAC 计算失败", ex);
        }
    }

    public record CreatedToken(
            String token,
            String sessionId,
            long userId,
            long issuedAt,
            long expiresAt,
            String backend
    ) {
    }

    public record VerificationResult(
            boolean valid,
            long userId,
            String sessionId,
            long expiresAt,
            double verificationMs,
            double renewalMs,
            boolean renewed,
            RenewalStatus renewalStatus,
            String backend
    ) {
        private static VerificationResult invalid(double verificationMs, String backend) {
            return new VerificationResult(false, 0L, null, 0L, verificationMs, 0.0,
                    false, RenewalStatus.NOT_NEEDED, backend);
        }

        private static VerificationResult valid(SessionRecord session, long expiresAt,
                                                double verificationMs, double renewalMs,
                                                boolean renewed, RenewalStatus renewalStatus,
                                                String backend) {
            return new VerificationResult(true, session.userId(), session.sessionId(), expiresAt,
                    verificationMs, renewalMs, renewed, renewalStatus, backend);
        }
    }

    public enum RenewalStatus {
        NOT_NEEDED,
        RENEWED,
        MAX_LIFETIME_REACHED,
        RENEWAL_FAILED
    }
}
