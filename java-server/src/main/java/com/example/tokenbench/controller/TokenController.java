package com.example.tokenbench.controller;

import com.example.tokenbench.service.TokenService;
import com.example.tokenbench.store.BackendType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 兼容旧压测路径，同时允许请求显式选择 MySQL 或 Redis。 */
@RestController
@RequestMapping("/token")
public class TokenController {

    private final TokenService tokenService;
    private final BackendType defaultBackend;

    public TokenController(
            TokenService tokenService,
            @Value("${storage.default-backend:redis}") String defaultBackend) {
        this.tokenService = tokenService;
        this.defaultBackend = BackendType.parse(defaultBackend, BackendType.REDIS);
    }

    /** 写：生成 token 并写入请求指定的后端。 */
    @PostMapping("/create")
    public Map<String, Object> create(
            @RequestParam(defaultValue = "10001") long userId,
            @RequestParam(defaultValue = "web") String device,
            @RequestParam(required = false) String backend) {
        BackendType selected = BackendType.parse(backend, defaultBackend);
        TokenService.CreatedToken created = tokenService.createToken(userId, device, selected);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("token", created.token());
        response.put("sessionId", created.sessionId());
        response.put("userId", created.userId());
        response.put("backend", created.backend());
        response.put("issuedAt", created.issuedAt());
        response.put("expiresAt", created.expiresAt());
        response.put("ttlSeconds", (created.expiresAt() - created.issuedAt()) / 1000L);
        return response;
    }

    /** 读：先校验 HMAC，再查询请求指定的后端。 */
    @PostMapping("/verify")
    public Map<String, Object> verify(
            @RequestBody Map<String, String> body,
            @RequestParam(required = false) String backend) {
        BackendType selected = BackendType.parse(backend, defaultBackend);
        TokenService.VerificationResult result = tokenService.verifyToken(body.get("token"), selected);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("valid", result.valid());
        response.put("backend", result.backend());
        response.put("userId", result.userId());
        response.put("sessionId", result.sessionId());
        response.put("expiresAt", result.expiresAt() == 0L ? null : result.expiresAt());
        response.put("verificationMs", result.verificationMs());
        response.put("renewed", result.renewed());
        response.put("renewalStatus", result.renewalStatus().name());
        response.put("renewalMs", result.renewalMs());
        return response;
    }

    /** 撤销会话，供后续 API Console 使用。 */
    @PostMapping("/revoke")
    public Map<String, Object> revoke(
            @RequestBody Map<String, String> body,
            @RequestParam(required = false) String backend) {
        BackendType selected = BackendType.parse(backend, defaultBackend);
        tokenService.revokeToken(body.get("token"), selected);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("backend", selected.wireValue());
        return response;
    }

    /** Python 压测启动时确认服务和默认后端标签。 */
    @GetMapping("/info")
    public Map<String, Object> info(@RequestParam(required = false) String backend) {
        BackendType selected = BackendType.parse(backend, defaultBackend);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("backend", selected.wireValue());
        response.put("defaultBackend", defaultBackend.wireValue());
        response.put("status", "UP");
        return response;
    }
}
