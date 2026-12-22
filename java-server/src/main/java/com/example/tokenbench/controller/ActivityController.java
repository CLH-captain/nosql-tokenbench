package com.example.tokenbench.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 项目操作日志接口；只展示有业务意义的动作，不记录页面导航和鼠标级事件。 */
@RestController
@RequestMapping("/api/activity")
@CrossOrigin
public class ActivityController {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ActivityController(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public Map<String, Object> list(
            @RequestParam(required = false) String date,
            @RequestParam(defaultValue = "50") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        LocalDate selectedDate = parseDate(date);
        List<Map<String, Object>> rows;
        if (selectedDate == null) {
            rows = jdbc.query("SELECT id, request_id, user_id, backend, action, result, detail_json, created_at "
                            + "FROM tb_login_audit ORDER BY created_at DESC LIMIT ?",
                    (rs, rowNum) -> activity(rs), safeLimit);
        } else {
            Timestamp start = Timestamp.valueOf(selectedDate.atStartOfDay());
            Timestamp end = Timestamp.valueOf(selectedDate.plusDays(1).atStartOfDay());
            rows = jdbc.query("SELECT id, request_id, user_id, backend, action, result, detail_json, created_at "
                            + "FROM tb_login_audit WHERE created_at >= ? AND created_at < ? "
                            + "ORDER BY created_at DESC LIMIT ?",
                    (rs, rowNum) -> activity(rs), start, end, safeLimit);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("mode", selectedDate == null ? "recent" : "date");
        response.put("date", selectedDate == null ? null : selectedDate.toString());
        response.put("count", rows.size());
        response.put("rows", rows);
        return response;
    }

    private Map<String, Object> activity(ResultSet rs) throws java.sql.SQLException {
        String backend = rs.getString("backend");
        String action = rs.getString("action");
        String result = rs.getString("result");
        String detailJson = rs.getString("detail_json");
        LocalDateTime createdAt = rs.getTimestamp("created_at").toLocalDateTime();

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("date", createdAt.toLocalDate().toString());
        row.put("time", createdAt.format(TIME));
        row.put("createdAt", createdAt.format(DATE_TIME));
        row.put("action", actionLabel(action));
        row.put("backend", backendLabel(backend));
        row.put("result", result);
        row.put("statusLabel", resultLabel(result));
        row.put("summary", summary(action, backend, detailJson));
        return row;
    }

    private String summary(String action, String backend, String detailJson) {
        Map<String, Object> detail = parseDetail(detailJson);
        String backendName = backendLabel(backend);
        String runId = String.valueOf(detail.getOrDefault("runId", "")).trim();
        return switch (action) {
            case "SESSION_CREATE" -> backendName + "演示创建了一个会话";
            case "SESSION_VERIFY" -> backendName + "完成了一次验签后查询";
            case "SESSION_REVOKE" -> backendName + "撤销了一个会话";
            case "VERIFY_CODE_SEND" -> backendName + "发送了一次验证码演示";
            case "VERIFY_CODE_VERIFY" -> backendName + "完成了一次验证码校验";
            case "RATE_LIMIT_CHECK" -> backendName + "执行了一次限流检查";
            case "BENCHMARK_START" -> "启动对比实验" + (runId.isBlank() ? "" : " · " + runId);
            case "BENCHMARK_FINISH" -> "完成对比实验" + (runId.isBlank() ? "" : " · " + runId);
            case "BENCHMARK_FAIL" -> "对比实验执行失败" + (runId.isBlank() ? "" : " · " + runId);
            case "BENCHMARK_INTERRUPTED" -> "对比实验被中断" + (runId.isBlank() ? "" : " · " + runId);
            case "BENCHMARK_CANCEL" -> "取消对比实验" + (runId.isBlank() ? "" : " · " + runId);
            default -> "完成一次项目操作";
        };
    }

    private Map<String, Object> parseDetail(String detailJson) {
        if (detailJson == null || detailJson.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(detailJson, new TypeReference<>() {
            });
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private String actionLabel(String action) {
        return switch (action) {
            case "SESSION_CREATE" -> "创建会话";
            case "SESSION_VERIFY" -> "验签后查询";
            case "SESSION_REVOKE" -> "撤销会话";
            case "VERIFY_CODE_SEND" -> "发送验证码";
            case "VERIFY_CODE_VERIFY" -> "验证验证码";
            case "RATE_LIMIT_CHECK" -> "限流检查";
            case "BENCHMARK_START" -> "启动对比实验";
            case "BENCHMARK_FINISH" -> "完成对比实验";
            case "BENCHMARK_FAIL" -> "实验失败";
            case "BENCHMARK_INTERRUPTED" -> "实验中断";
            case "BENCHMARK_CANCEL" -> "取消实验";
            default -> action;
        };
    }

    private String resultLabel(String result) {
        return switch (result) {
            case "SUCCESS", "ALLOWED" -> "已完成";
            case "REJECTED", "BLOCKED" -> "已拦截";
            case "CANCELLED" -> "已取消";
            case "INTERRUPTED" -> "已中断";
            case "FAILED" -> "失败";
            default -> result;
        };
    }

    private String backendLabel(String backend) {
        return switch (backend == null ? "" : backend.toLowerCase()) {
            case "redis" -> "Redis";
            case "mysql" -> "MySQL";
            case "system" -> "系统";
            default -> backend == null || backend.isBlank() ? "系统" : backend;
        };
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }
}
