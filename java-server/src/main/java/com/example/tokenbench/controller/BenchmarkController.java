package com.example.tokenbench.controller;

import com.example.tokenbench.service.RateLimitService;
import com.example.tokenbench.service.TokenService;
import com.example.tokenbench.service.VerificationCodeService;
import com.example.tokenbench.store.BackendType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 正式 runner 使用的业务阶段接口，不写每请求审计，避免统计口径被审计表放大。 */
@RestController
@RequestMapping("/api/benchmark")
@CrossOrigin
public class BenchmarkController {

    private final RateLimitService rateLimits;
    private final VerificationCodeService verificationCodes;
    private final TokenService tokenService;
    private final BackendType defaultBackend;

    public BenchmarkController(
            RateLimitService rateLimits,
            VerificationCodeService verificationCodes,
            TokenService tokenService,
            @Value("${storage.default-backend:redis}") String defaultBackend) {
        this.rateLimits = rateLimits;
        this.verificationCodes = verificationCodes;
        this.tokenService = tokenService;
        this.defaultBackend = BackendType.parse(defaultBackend, BackendType.REDIS);
    }

    @PostMapping("/rate-limit/check")
    public Map<String, Object> checkRateLimit(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        BackendType backend = backend(input.get("backend"));
        String subjectKey = stringValue(input.get("subjectKey"), "benchmark-user");
        String route = stringValue(input.get("route"), "session/verify");
        int limit = intValue(input.get("limit"), 1_000_000);
        int windowSeconds = intValue(input.get("windowSeconds"), 60);
        RateLimitService.Decision result = rateLimits.check(subjectKey, route, limit, windowSeconds, backend);
        return Map.of(
                "backend", result.backend(),
                "allowed", result.allowed(),
                "count", result.count(),
                "remaining", result.remaining(),
                "resetAt", result.resetAt());
    }

    @PostMapping("/verification/prepare")
    public Map<String, Object> prepareVerification(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String scenePrefix = stringValue(input.get("scenePrefix"), "bench_code_");
        int count = intValue(input.get("count"), 2_000);
        String code = stringValue(input.get("code"), "123456");
        long ttlSeconds = longValue(input.get("ttlSeconds"), 300L);
        int prepared = verificationCodes.prepareBenchmarkCodes(
                userId, scenePrefix, count, code, backend, ttlSeconds);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("backend", backend.wireValue());
        response.put("userId", userId);
        response.put("scenePrefix", scenePrefix);
        response.put("count", prepared);
        response.put("ttlSeconds", ttlSeconds);
        return response;
    }

    @PostMapping("/verification/verify")
    public Map<String, Object> verifyVerification(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String scene = stringValue(input.get("scene"), "benchmark");
        String code = stringValue(input.get("code"), "123456");
        VerificationCodeService.VerificationResult result = verificationCodes.verify(
                userId, scene, code, backend);
        return Map.of(
                "backend", result.backend(),
                "valid", result.valid(),
                "consumed", result.consumed());
    }

    /** 为正式 verify 压测准备临近空闲 TTL 阈值的合法会话；setup 请求不进入正式统计。 */
    @PostMapping("/session/prepare-renewal")
    public Map<String, Object> prepareRenewalSessions(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String device = stringValue(input.get("device"), "bench-renewal");
        int count = intValue(input.get("count"), 1_000);
        long requestedRemaining = longValue(input.get("remainingTtlSeconds"), 600L);
        long remainingTtlSeconds = tokenService.normalizedRenewalRemainingTtlSeconds(requestedRemaining);
        List<Map<String, Object>> tokens = tokenService
                .prepareRenewalTokens(userId, device, backend, count, remainingTtlSeconds)
                .stream()
                .map(created -> Map.<String, Object>of(
                        "token", created.token(),
                        "sessionId", created.sessionId(),
                        "userId", created.userId(),
                        "issuedAt", created.issuedAt(),
                        "expiresAt", created.expiresAt()))
                .toList();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("backend", backend.wireValue());
        response.put("count", tokens.size());
        response.put("remainingTtlSeconds", remainingTtlSeconds);
        response.put("tokens", tokens);
        return response;
    }

    private BackendType backend(Object value) {
        return BackendType.parse(value == null ? null : String.valueOf(value), defaultBackend);
    }

    private String stringValue(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private int intValue(Object value, int fallback) {
        return (int) longValue(value, fallback);
    }

    private long longValue(Object value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
