package com.example.tokenbench.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** 单进程本机实验执行器：Java 负责生命周期，Python 负责并发和 CSV 统计。 */
@Service
public class ExperimentService {

    private static final DateTimeFormatter RUN_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbc;
    private final AuditService audits;
    private final AtomicReference<RunningRun> current = new AtomicReference<>();
    private final String pythonCommand;
    private final String runnerScript;
    private final String rawPath;
    private final String summaryPath;
    private final String manifestPath;
    private final String runLogDir;
    private final String baseUrl;
    private final long sessionIdleTtlSeconds;
    private final long sessionMaxLifetimeSeconds;
    private final double renewalThresholdRatio;

    public ExperimentService(
            ObjectMapper objectMapper,
            JdbcTemplate jdbc,
            AuditService audits,
            @Value("${bench.python-command:python}") String pythonCommand,
            @Value("${bench.runner-script:../python-loadtest/runner.py}") String runnerScript,
            @Value("${bench.raw-path:../python-loadtest/bench_raw.csv}") String rawPath,
            @Value("${bench.summary-path:../python-loadtest/bench_summary.csv}") String summaryPath,
            @Value("${bench.manifest-path:../python-loadtest/bench_manifest.json}") String manifestPath,
            @Value("${bench.run-log-dir:../python-loadtest/runs}") String runLogDir,
            @Value("${server.port:8080}") int serverPort,
            @Value("${storage.session-ttl-seconds:7200}") long sessionIdleTtlSeconds,
            @Value("${storage.session-max-lifetime-seconds:86400}") long sessionMaxLifetimeSeconds,
            @Value("${storage.renewal-threshold-ratio:0.20}") double renewalThresholdRatio) {
        this.objectMapper = objectMapper;
        this.jdbc = jdbc;
        this.audits = audits;
        this.pythonCommand = pythonCommand;
        this.runnerScript = runnerScript;
        this.rawPath = rawPath;
        this.summaryPath = summaryPath;
        this.manifestPath = manifestPath;
        this.runLogDir = runLogDir;
        this.baseUrl = "http://127.0.0.1:" + serverPort;
        this.sessionIdleTtlSeconds = sessionIdleTtlSeconds;
        this.sessionMaxLifetimeSeconds = sessionMaxLifetimeSeconds;
        this.renewalThresholdRatio = renewalThresholdRatio;
    }

    public synchronized Map<String, Object> start(Map<String, Object> request) {
        RunningRun active = current.get();
        if (active != null && active.process().isAlive()) {
            throw new IllegalStateException("已有实验正在运行：" + active.runId());
        }
        Map<String, Object> normalized = normalizeConfig(request == null ? Map.of() : request);
        String runId = "run_" + LocalDateTime.now().format(RUN_TIME) + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        Path logDir = resolve(runLogDir);
        Path configFile = logDir.resolve(runId + ".config.json");
        Path statusFile = logDir.resolve(runId + ".status.json");
        Path logFile = logDir.resolve(runId + ".log");
        try {
            Files.createDirectories(logDir);
            Map<String, Object> runnerConfig = new LinkedHashMap<>(normalized);
            runnerConfig.put("runId", runId);
            runnerConfig.put("baseUrl", baseUrl);
            runnerConfig.put("rawPath", resolve(rawPath).toString());
            runnerConfig.put("summaryPath", resolve(summaryPath).toString());
            runnerConfig.put("manifestPath", resolve(manifestPath).toString());
            runnerConfig.put("statusPath", statusFile.toString());
            runnerConfig.put("startedAt", Instant.now().toString());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(configFile.toFile(), runnerConfig);
            writeStatus(statusFile, status(runId, "queued", "", 0, "等待 Python runner 启动", statusFile, logFile));
            jdbc.update("INSERT INTO tb_benchmark_run "
                            + "(run_id, status, config_json, output_dir) VALUES (?, ?, ?, ?)",
                    runId, "QUEUED", objectMapper.writeValueAsString(runnerConfig), resolve(rawPath).getParent().toString());

            ProcessBuilder builder = new ProcessBuilder(
                    pythonCommand, resolve(runnerScript).toString(), "--config", configFile.toString());
            builder.directory(Path.of(System.getProperty("user.dir")).toFile());
            builder.redirectErrorStream(true);
            builder.redirectOutput(logFile.toFile());
            Process process = builder.start();
            RunningRun running = new RunningRun(runId, process, statusFile, logFile, configFile);
            current.set(running);
            updateDatabase(runId, "RUNNING", null);
            Thread monitor = new Thread(() -> monitor(running), "tokenbench-runner-" + runId);
            monitor.setDaemon(true);
            monitor.start();
            return status(runId, "running", "starting", 0, "实验已启动", statusFile, logFile);
        } catch (Exception ex) {
            throw new IllegalStateException("实验启动失败：" + rootMessage(ex), ex);
        }
    }

    public Map<String, Object> status(String runId) {
        validateRunId(runId);
        reconcileStaleRun(runId);
        Path statusFile = resolve(runLogDir).resolve(runId + ".status.json");
        if (Files.isRegularFile(statusFile)) {
            try {
                return objectMapper.readValue(statusFile.toFile(), new TypeReference<>() {
                });
            } catch (IOException ignored) {
                // fall through to a minimal response
            }
        }
        RunningRun run = current.get();
        if (run != null && run.runId().equals(runId)) {
            return status(runId, run.process().isAlive() ? "running" : "finished", "", 0,
                    "状态文件尚未写出", run.statusFile(), run.logFile());
        }
        return Map.of("runId", runId, "status", "unknown", "message", "找不到该实验批次");
    }

    public synchronized Map<String, Object> cancel(String runId) {
        validateRunId(runId);
        RunningRun run = current.get();
        if (run == null || !run.runId().equals(runId) || !run.process().isAlive()) {
            return status(runId);
        }
        run.process().destroy();
        updateDatabase(runId, "CANCELLED", "用户请求取消");
        writeStatus(run.statusFile(), status(runId, "cancelled", "", 0, "已请求取消", run.statusFile(), run.logFile()));
        return status(runId);
    }

    public boolean isRunning() {
        RunningRun run = current.get();
        return run != null && run.process().isAlive();
    }

    /**
     * 读取实验批次索引，不暴露工作目录和状态文件路径。
     * 配置保留在 JSON 中，前端据此准确展示阶段、并发和请求规模。
     */
    public Map<String, Object> history(int limit) {
        reconcileStaleRuns();
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<Map<String, Object>> rows = jdbc.query(
                "SELECT run_id, status, config_json, started_at, finished_at, created_at, error_message "
                        + "FROM tb_benchmark_run "
                        + "ORDER BY COALESCE(finished_at, started_at, created_at) DESC LIMIT ?",
                this::benchmarkRun,
                safeLimit);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("count", rows.size());
        response.put("rows", rows);
        return response;
    }

    private Map<String, Object> benchmarkRun(ResultSet rs, int rowNum) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("runId", rs.getString("run_id"));
        row.put("status", rs.getString("status"));
        row.put("config", publicConfig(parseConfig(rs.getString("config_json"))));
        row.put("startedAt", formatTimestamp(rs.getTimestamp("started_at")));
        row.put("finishedAt", formatTimestamp(rs.getTimestamp("finished_at")));
        row.put("createdAt", formatTimestamp(rs.getTimestamp("created_at")));
        row.put("errorMessage", rs.getString("error_message"));
        return row;
    }

    private Map<String, Object> parseConfig(String value) {
        if (value == null || value.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(value, new TypeReference<>() {
            });
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private Map<String, Object> publicConfig(Map<String, Object> source) {
        List<String> fields = List.of(
                "backends", "operations", "concurrency", "requestsPerLevel", "repetitions",
                "warmupTokens", "verifyWarmupRequests", "backendOrder", "excludeWarmup", "timeoutMs", "verificationFixtureUserId",
                "verificationFixtureTtlSeconds", "sessionIdleTtlSeconds", "sessionMaxLifetimeSeconds",
                "renewalThresholdRatio", "renewalRequestRatio", "renewalRemainingTtlSeconds");
        Map<String, Object> safe = new LinkedHashMap<>();
        for (String field : fields) {
            if (source.containsKey(field)) {
                safe.put(field, source.get(field));
            }
        }
        return safe;
    }

    private String formatTimestamp(java.sql.Timestamp value) {
        return value == null ? null : value.toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    private void monitor(RunningRun run) {
        try {
            int exitCode = run.process().waitFor();
            Map<String, Object> finalStatus = readStatus(run.statusFile());
            String state = String.valueOf(finalStatus.getOrDefault("status", exitCode == 0 ? "succeeded" : "failed"));
            if ("running".equalsIgnoreCase(state) || "queued".equalsIgnoreCase(state)) {
                state = exitCode == 0 ? "succeeded" : "failed";
            }
            updateDatabase(run.runId(), state.toUpperCase(), exitCode == 0 ? null : "runner exit=" + exitCode);
            recordFinalActivity(run.runId(), state, exitCode);
            if ("succeeded".equalsIgnoreCase(state) || "failed".equalsIgnoreCase(state)) {
                if ("succeeded".equalsIgnoreCase(state)) {
                    persistRawResults(run.runId());
                }
                finalStatus = new LinkedHashMap<>(finalStatus);
                finalStatus.put("status", state);
                finalStatus.put("exitCode", exitCode);
                finalStatus.put("finishedAt", Instant.now().toString());
                writeStatus(run.statusFile(), finalStatus);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            updateDatabase(run.runId(), "INTERRUPTED", "runner monitor interrupted");
            Map<String, Object> interrupted = readStatus(run.statusFile());
            interrupted.put("status", "interrupted");
            interrupted.put("message", "实验监控线程中断，已保留已写入结果");
            interrupted.put("finishedAt", Instant.now().toString());
            writeStatus(run.statusFile(), interrupted);
        } finally {
            current.compareAndSet(run, null);
        }
    }

    private void recordFinalActivity(String runId, String state, int exitCode) {
        String action = switch (state.toLowerCase()) {
            case "succeeded" -> "BENCHMARK_FINISH";
            case "cancelled" -> "BENCHMARK_CANCEL";
            case "interrupted" -> "BENCHMARK_INTERRUPTED";
            default -> "BENCHMARK_FAIL";
        };
        String result = switch (state.toLowerCase()) {
            case "succeeded" -> "SUCCESS";
            case "cancelled" -> "CANCELLED";
            case "interrupted" -> "INTERRUPTED";
            default -> "FAILED";
        };
        audits.recordSystem(action, result, Map.of("runId", runId, "exitCode", exitCode));
    }

    /**
     * Java 服务重启后，页面可能遗留 RUNNING/QUEUED 批次，但已经没有对应的 runner 进程。
     * 这些批次不能继续显示为运行中，统一标记为 INTERRUPTED，并保留已经写入的结果。
     */
    @PostConstruct
    private void reconcileOnStartup() {
        reconcileStaleRuns();
    }

    private void reconcileStaleRuns() {
        try {
            List<String> runIds = jdbc.queryForList(
                    "SELECT run_id FROM tb_benchmark_run WHERE status IN ('RUNNING','QUEUED')",
                    String.class);
            runIds.forEach(this::reconcileStaleRun);
        } catch (RuntimeException ignored) {
            // 启动恢复只负责修正索引，不应阻断 Java API 启动。
        }
    }

    private void reconcileStaleRun(String runId) {
        RunningRun active = current.get();
        if (active != null && active.runId().equals(runId)) {
            return;
        }
        try {
            Map<String, Object> currentStatus = readStatus(resolve(runLogDir).resolve(runId + ".status.json"));
            String state = String.valueOf(currentStatus.getOrDefault("status", "")).toLowerCase();
            if (!"running".equals(state) && !"queued".equals(state)) {
                return;
            }
            markInterrupted(runId, currentStatus, "Java 服务重启或 runner 进程退出导致实验中断");
        } catch (RuntimeException ignored) {
            // 单个旧批次异常不影响其他历史批次加载。
        }
    }

    private void markInterrupted(String runId, Map<String, Object> oldStatus, String message) {
        updateDatabase(runId, "INTERRUPTED", message);
        Map<String, Object> interrupted = new LinkedHashMap<>(oldStatus);
        interrupted.put("runId", runId);
        interrupted.put("status", "interrupted");
        interrupted.put("message", message + "，已保留已写入结果");
        interrupted.put("finishedAt", Instant.now().toString());
        writeStatus(resolve(runLogDir).resolve(runId + ".status.json"), interrupted);
        recordFinalActivity(runId, "interrupted", -1);
    }

    private Map<String, Object> normalizeConfig(Map<String, Object> input) {
        List<String> operations = stringList(input.get("operations"),
                List.of("verify", "rate_limit", "code_verify"));
        List<String> backends = stringList(input.get("backends"), List.of("mysql", "redis"));
        List<Integer> concurrency = integerList(input.get("concurrency"),
                List.of(10, 50, 100, 200, 400, 600, 800, 1000, 1500, 2000));
        operations = operations.stream()
                .filter(value -> value.equals("create") || value.equals("verify")
                        || value.equals("rate_limit") || value.equals("code_verify"))
                .distinct().toList();
        backends = backends.stream().filter(value -> value.equals("mysql") || value.equals("redis")).distinct().toList();
        concurrency = concurrency.stream().filter(value -> value > 0 && value <= 5000).distinct().sorted().toList();
        if (operations.isEmpty() || backends.isEmpty() || concurrency.isEmpty()) {
            throw new IllegalArgumentException("operations、backends、concurrency 不能为空");
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("operations", operations);
        config.put("backends", backends);
        config.put("concurrency", concurrency);
        config.put("requestsPerLevel", boundedInt(input.get("requestsPerLevel"), 2_000, 1, 2_000_000));
        config.put("repetitions", boundedInt(input.get("repetitions"), 2, 1, 20));
        config.put("warmupTokens", boundedInt(input.get("warmupTokens"), 50_000, 0, 100_000));
        config.put("verifyWarmupRequests", boundedInt(input.get("verifyWarmupRequests"), 5_000, 0, 100_000));
        config.put("backendOrder", "alternating-per-repeat");
        config.put("sessionIdleTtlSeconds", sessionIdleTtlSeconds);
        config.put("sessionMaxLifetimeSeconds", sessionMaxLifetimeSeconds);
        config.put("renewalThresholdRatio", renewalThresholdRatio);
        config.put("renewalRequestRatio",
                boundedDouble(input.get("renewalRequestRatio"), 0.80, 0d, 1d));
        int maxRenewalRemainingSeconds = Math.max(30,
                (int) Math.floor(sessionIdleTtlSeconds * renewalThresholdRatio));
        config.put("renewalRemainingTtlSeconds",
                boundedInt(input.get("renewalRemainingTtlSeconds"), 600, 30, maxRenewalRemainingSeconds));
        config.put("excludeWarmup", Boolean.parseBoolean(String.valueOf(input.getOrDefault("excludeWarmup", true))));
        config.put("timeoutMs", boundedInt(input.get("timeoutMs"), 10_000, 100, 120_000));
        config.put("verificationFixtureUserId",
                boundedInt(input.get("verificationFixtureUserId"), 10001, 1, 2_000_000));
        String fixtureCode = String.valueOf(input.getOrDefault("verificationFixtureCode", "123456"));
        config.put("verificationFixtureCode", fixtureCode.matches("\\d{6}") ? fixtureCode : "123456");
        config.put("verificationFixtureTtlSeconds",
                boundedInt(input.get("verificationFixtureTtlSeconds"), 300, 30, 3600));
        return config;
    }

    private List<String> stringList(Object value, List<String> fallback) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return new ArrayList<>(fallback);
        }
        return list.stream().map(String::valueOf).toList();
    }

    private List<Integer> integerList(Object value, List<Integer> fallback) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return new ArrayList<>(fallback);
        }
        return list.stream().map(item -> {
            if (item instanceof Number number) {
                return number.intValue();
            }
            return Integer.parseInt(String.valueOf(item));
        }).toList();
    }

    private int boundedInt(Object value, int fallback, int min, int max) {
        int parsed;
        try {
            parsed = value instanceof Number number ? number.intValue() : Integer.parseInt(String.valueOf(value));
        } catch (Exception ignored) {
            parsed = fallback;
        }
        return Math.max(min, Math.min(max, parsed));
    }

    private double boundedDouble(Object value, double fallback, double min, double max) {
        double parsed;
        try {
            parsed = value instanceof Number number ? number.doubleValue() : Double.parseDouble(String.valueOf(value));
        } catch (Exception ignored) {
            parsed = fallback;
        }
        return Math.max(min, Math.min(max, parsed));
    }

    private Map<String, Object> status(String runId, String state, String backend, int progress,
                                       String message, Path statusFile, Path logFile) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("runId", runId);
        response.put("status", state);
        response.put("backend", backend);
        response.put("progress", progress);
        response.put("message", message);
        response.put("statusPath", statusFile.toAbsolutePath().toString());
        response.put("logPath", logFile.toAbsolutePath().toString());
        return response;
    }

    private Map<String, Object> readStatus(Path path) {
        try {
            return objectMapper.readValue(path.toFile(), new TypeReference<>() {
            });
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    private void writeStatus(Path path, Map<String, Object> status) {
        try {
            Files.createDirectories(path.getParent());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), status);
        } catch (IOException ex) {
            throw new IllegalStateException("写入 runner 状态失败", ex);
        }
    }

    private void updateDatabase(String runId, String state, String error) {
        try {
            if (error == null) {
                jdbc.update("UPDATE tb_benchmark_run SET status = ?, "
                                + "started_at = COALESCE(started_at, CURRENT_TIMESTAMP(3)), "
                                + "finished_at = CASE WHEN ? IN ('SUCCEEDED','FAILED','CANCELLED','INTERRUPTED') "
                                + "THEN CURRENT_TIMESTAMP(3) ELSE finished_at END WHERE run_id = ?",
                        state, state, runId);
            } else {
                jdbc.update("UPDATE tb_benchmark_run SET status = ?, error_message = ?, "
                                + "finished_at = CURRENT_TIMESTAMP(3) WHERE run_id = ?", state, error, runId);
            }
        } catch (RuntimeException ignored) {
            // runner 文件是主状态来源，数据库索引失败不应阻断本机执行器回收。
        }
    }

    /** 将 raw 文件索引入 MySQL，文件仍是前端和报告的主结果源。 */
    private void persistRawResults(String runId) {
        Path file = resolve(rawPath);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(file);
            if (lines.size() < 2) {
                return;
            }
            List<String> header = csvLine(lines.get(0).replace("\uFEFF", ""));
            Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < header.size(); i++) {
                index.put(header.get(i).trim(), i);
            }
            jdbc.update("DELETE FROM tb_benchmark_result WHERE run_id = ?", runId);
            for (String line : lines.subList(1, lines.size())) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> values = csvLine(line);
                if (!runId.equals(value(values, index, "run_id"))) {
                    continue;
                }
                jdbc.update("INSERT INTO tb_benchmark_result "
                                + "(run_id, backend, operation, concurrency, repeat_index, phase, total_requests, "
                                + "success_requests, duration_ms, qps, avg_ms, min_ms, p50_ms, p95_ms, p99_ms, "
                                + "max_ms, errors, error_rate, token_pool_size, renewal_requests, "
                                + "renewal_success_requests, renewal_failed_requests, renewal_rate, renewal_p99_ms) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        runId,
                        value(values, index, "backend"),
                        value(values, index, "operation"),
                        integer(values, index, "concurrency"),
                        integer(values, index, "repeat_index"),
                        value(values, index, "phase"),
                        integer(values, index, "total_requests"),
                        integer(values, index, "success_requests"),
                        decimal(values, index, "duration_ms"),
                        decimal(values, index, "qps"),
                        decimal(values, index, "avg_ms"),
                        decimal(values, index, "min_ms"),
                        decimal(values, index, "p50_ms"),
                        decimal(values, index, "p95_ms"),
                        decimal(values, index, "p99_ms"),
                        decimal(values, index, "max_ms"),
                        integer(values, index, "errors"),
                        decimal(values, index, "error_rate"),
                        integer(values, index, "token_pool_size"),
                        integer(values, index, "renewal_requests"),
                        integer(values, index, "renewal_success_requests"),
                        integer(values, index, "renewal_failed_requests"),
                        decimal(values, index, "renewal_rate"),
                        decimal(values, index, "renewal_p99_ms"));
            }
        } catch (Exception ignored) {
            // 结果 CSV 和 manifest 已写成功时，索引表故障不覆盖主实验结果；Health/日志可定位。
        }
    }

    private List<String> csvLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (ch == ',' && !quoted) {
                values.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        values.add(current.toString());
        return values;
    }

    private String value(List<String> values, Map<String, Integer> index, String key) {
        Integer position = index.get(key);
        return position == null || position >= values.size() ? "" : values.get(position).trim();
    }

    private int integer(List<String> values, Map<String, Integer> index, String key) {
        try {
            return Integer.parseInt(value(values, index, key));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private BigDecimal decimal(List<String> values, Map<String, Integer> index, String key) {
        try {
            return new BigDecimal(value(values, index, key));
        } catch (NumberFormatException ignored) {
            return BigDecimal.ZERO;
        }
    }

    private Path resolve(String configured) {
        return Path.of(configured).toAbsolutePath().normalize();
    }

    private void validateRunId(String runId) {
        if (runId == null || !runId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("非法 runId");
        }
    }

    private String rootMessage(Exception ex) {
        Throwable current = ex;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private record RunningRun(String runId, Process process, Path statusFile, Path logFile, Path configFile) {
    }
}
