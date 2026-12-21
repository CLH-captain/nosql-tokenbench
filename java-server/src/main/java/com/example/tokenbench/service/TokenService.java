package com.example.tokenbench.service;

import com.example.tokenbench.store.BackendType;
import com.example.tokenbench.store.SessionRecord;
import com.example.tokenbench.store.TokenStoreRouter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/** Token 生成与安全校验：两个后端共用同一套 HMAC + hash + storage lookup 链路。 */
@Service
public class TokenService {

    private static final byte[] SECRET = "bench-secret-key-2026".getBytes(StandardCharsets.UTF_8);

    private final TokenStoreRouter storeRouter;
    private final SecureRandom random = new SecureRandom();
    private final long ttlMs;

    public TokenService(
            TokenStoreRouter storeRouter,
            @Value("${storage.session-ttl-seconds:7200}") long ttlSeconds) {
        this.storeRouter = storeRouter;
        this.ttlMs = ttlSeconds * 1000L;
    }

    public CreatedToken createToken(long userId, String device, BackendType backend) {
        long now = System.currentTimeMillis();
        String payload = userId + ":" + random.nextLong() + ":" + now;
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = hmacSha256(body);
        String token = body + "." + signature;
        String sessionId = UUID.randomUUID().toString();
        long expiresAt = now + ttlMs;

        SessionRecord session = new SessionRecord(
                sessionId,
                sha256(token),
                userId,
                device == null || device.isBlank() ? "web" : device,
                now,
                expiresAt,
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
        Optional<SessionRecord> session = storeRouter.forBackend(backend).findByTokenHash(tokenHash);
        if (session.isEmpty()) {
            return VerificationResult.invalid(elapsedMs(started), backend.wireValue());
        }

        SessionRecord value = session.get();
        boolean valid = !value.revoked() && value.expiresAt() > System.currentTimeMillis();
        if (!valid) {
            return VerificationResult.invalid(elapsedMs(started), backend.wireValue());
        }
        return new VerificationResult(
                true,
                value.userId(),
                value.sessionId(),
                value.expiresAt(),
                elapsedMs(started),
                backend.wireValue());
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
            String backend
    ) {
        private static VerificationResult invalid(double verificationMs, String backend) {
            return new VerificationResult(false, 0L, null, 0L, verificationMs, backend);
        }
    }
}
