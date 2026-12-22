package com.example.tokenbench.controller;

import com.example.tokenbench.service.AuditService;
import com.example.tokenbench.service.RateLimitService;
import com.example.tokenbench.service.TokenService;
import com.example.tokenbench.service.VerificationCodeService;
import com.example.tokenbench.store.BackendType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** v2.1 现场业务接口；正式 benchmark 仍调用旧路径，保持统计口径不被审计旁路干扰。 */
@RestController
@RequestMapping("/api/auth")
@CrossOrigin
public class AuthController {

    private final TokenService tokenService;
    private final VerificationCodeService verificationCodes;
    private final RateLimitService rateLimits;
    private final AuditService audits;
    private final BackendType defaultBackend;

    public AuthController(
            TokenService tokenService,
            VerificationCodeService verificationCodes,
            RateLimitService rateLimits,
            AuditService audits,
            @Value("${storage.default-backend:redis}") String defaultBackend) {
        this.tokenService = tokenService;
        this.verificationCodes = verificationCodes;
        this.rateLimits = rateLimits;
        this.audits = audits;
        this.defaultBackend = BackendType.parse(defaultBackend, BackendType.REDIS);
    }

    @PostMapping("/session/create")
    public Map<String, Object> createSession(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String device = stringValue(input.get("device"), "web-console");
        TokenService.CreatedToken created = tokenService.createToken(userId, device, backend);
        audits.record(requestId, userId, backend.wireValue(), "SESSION_CREATE", "SUCCESS",
                Map.of("device", device, "sessionId", created.sessionId()));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", created.backend());
        response.put("sessionId", created.sessionId());
        response.put("userId", created.userId());
        response.put("token", created.token());
        response.put("issuedAt", created.issuedAt());
        response.put("expiresAt", created.expiresAt());
        response.put("ttlSeconds", (created.expiresAt() - created.issuedAt()) / 1000L);
        return response;
    }

    @PostMapping("/session/verify")
    public Map<String, Object> verifySession(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        String token = stringValue(input.get("token"), "");
        TokenService.VerificationResult result = tokenService.verifyToken(token, backend);
        audits.record(requestId, result.userId() == 0L ? null : result.userId(), backend.wireValue(),
                "SESSION_VERIFY", result.valid() ? "SUCCESS" : "REJECTED",
                Map.of("verificationMs", result.verificationMs(),
                        "renewed", result.renewed(),
                        "renewalStatus", result.renewalStatus().name()));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", result.backend());
        response.put("valid", result.valid());
        response.put("userId", result.userId() == 0L ? null : result.userId());
        response.put("sessionId", result.sessionId());
        response.put("expiresAt", result.expiresAt() == 0L ? null : result.expiresAt());
        response.put("lookupMs", result.verificationMs());
        response.put("verificationMs", result.verificationMs());
        response.put("renewed", result.renewed());
        response.put("renewalStatus", result.renewalStatus().name());
        response.put("renewalMs", result.renewalMs());
        return response;
    }

    @PostMapping("/session/revoke")
    public Map<String, Object> revokeSession(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        String token = stringValue(input.get("token"), "");
        tokenService.revokeToken(token, backend);
        audits.record(requestId, null, backend.wireValue(), "SESSION_REVOKE", "SUCCESS", Map.of());
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", backend.wireValue());
        response.put("ok", true);
        return response;
    }

    @PostMapping("/verification/send")
    public Map<String, Object> sendVerificationCode(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String scene = stringValue(input.get("scene"), "login");
        VerificationCodeService.IssuedCode issued = verificationCodes.issue(userId, scene, backend);
        audits.record(requestId, userId, backend.wireValue(), "VERIFY_CODE_SEND", "SUCCESS",
                Map.of("scene", issued.scene(), "expiresAt", issued.expiresAt()));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", issued.backend());
        response.put("userId", userId);
        response.put("scene", issued.scene());
        response.put("demoCode", issued.demoCode());
        response.put("expiresAt", issued.expiresAt());
        response.put("ttlSeconds", issued.ttlSeconds());
        return response;
    }

    @PostMapping("/verification/verify")
    public Map<String, Object> verifyVerificationCode(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        long userId = longValue(input.get("userId"), 10001L);
        String scene = stringValue(input.get("scene"), "login");
        String code = stringValue(input.get("code"), "");
        VerificationCodeService.VerificationResult result = verificationCodes.verify(userId, scene, code, backend);
        audits.record(requestId, userId, backend.wireValue(), "VERIFY_CODE_VERIFY",
                result.valid() ? "SUCCESS" : "REJECTED", Map.of("scene", scene));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", result.backend());
        response.put("valid", result.valid());
        response.put("consumed", result.consumed());
        return response;
    }

    @PostMapping("/rate-limit/check")
    public Map<String, Object> checkRateLimit(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String requestId = requestId();
        BackendType backend = backend(input.get("backend"));
        String subjectKey = stringValue(input.get("subjectKey"), "demo-user");
        String route = stringValue(input.get("route"), "session/verify");
        int limit = (int) longValue(input.get("limit"), 10L);
        int windowSeconds = (int) longValue(input.get("windowSeconds"), 60L);
        RateLimitService.Decision result = rateLimits.check(subjectKey, route, limit, windowSeconds, backend);
        audits.record(requestId, null, backend.wireValue(), "RATE_LIMIT_CHECK",
                result.allowed() ? "ALLOWED" : "BLOCKED", Map.of("route", route, "count", result.count()));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", requestId);
        response.put("backend", result.backend());
        response.put("allowed", result.allowed());
        response.put("count", result.count());
        response.put("remaining", result.remaining());
        response.put("resetAt", result.resetAt());
        return response;
    }

    private BackendType backend(Object value) {
        return BackendType.parse(value == null ? null : String.valueOf(value), defaultBackend);
    }

    private String requestId() {
        return "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    private long longValue(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? fallback : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private int intValue(Object value, int fallback) {
        return (int) longValue(value, fallback);
    }

    private String stringValue(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }
}
