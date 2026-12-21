package com.example.tokenbench.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/** 只为现场业务 API 记录审计；旧 /token/* 压测路径不调用它，避免污染性能变量。 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuditService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void record(String requestId, Long userId, String backend, String action,
                       String result, Map<String, ?> detail) {
        try {
            String detailJson = objectMapper.writeValueAsString(detail == null ? Map.of() : detail);
            jdbc.update("INSERT INTO tb_login_audit "
                            + "(request_id, user_id, backend, action, result, detail_json) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    requestId, userId, backend, action, result, detailJson);
        } catch (JsonProcessingException ex) {
            log.warn("审计详情序列化失败 requestId={}", requestId, ex);
        } catch (RuntimeException ex) {
            // 审计是旁路能力，不能让演示中的核心认证动作因为审计表异常而整体不可用。
            log.warn("审计写入失败 requestId={}", requestId, ex);
        }
    }

    public void recordSystem(String action, String result, Map<String, ?> detail) {
        record("op_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
                null, "system", action, result, detail);
    }
}
