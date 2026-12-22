package com.example.tokenbench.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 将“服务能不能跑”拆成可定位的 Java、MySQL、Redis、schema、目录和 runner 检查。 */
@Service
public class HealthService {

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final DataSource dataSource;
    private final ExperimentService experiments;
    private final String rawPath;
    private final String summaryPath;
    private final String manifestPath;
    private final String runnerScript;

    public HealthService(
            JdbcTemplate jdbc,
            StringRedisTemplate redis,
            DataSource dataSource,
            ExperimentService experiments,
            @Value("${bench.raw-path:../python-loadtest/bench_raw.csv}") String rawPath,
            @Value("${bench.summary-path:../python-loadtest/bench_summary.csv}") String summaryPath,
            @Value("${bench.manifest-path:../python-loadtest/bench_manifest.json}") String manifestPath,
            @Value("${bench.runner-script:../python-loadtest/runner.py}") String runnerScript) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.dataSource = dataSource;
        this.experiments = experiments;
        this.rawPath = rawPath;
        this.summaryPath = summaryPath;
        this.manifestPath = manifestPath;
        this.runnerScript = runnerScript;
    }

    public Map<String, Object> check(boolean details) {
        Map<String, Object> components = new LinkedHashMap<>();
        components.put("java", probeJava());
        components.put("mysql", probeMysql());
        components.put("redis", probeRedis());
        components.put("schema", probeSchema());
        components.put("resultDirectory", probeResultDirectory());
        components.put("runner", probeRunner());

        boolean requiredUp = List.of("java", "mysql", "redis", "schema", "resultDirectory")
                .stream()
                .allMatch(name -> "UP".equals(((Map<?, ?>) components.get(name)).get("status")));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", requiredUp ? "UP" : "DEGRADED");
        response.put("checkedAt", Instant.now().toString());
        response.put("components", components);
        response.put("runnerActive", experiments.isRunning());
        response.put("defaultBackend", "redis");
        if (details) {
            response.put("javaVersion", System.getProperty("java.version"));
            response.put("javaHome", System.getProperty("java.home"));
            response.put("workingDirectory", Path.of(System.getProperty("user.dir")).toAbsolutePath().toString());
            response.put("resultPaths", Map.of(
                    "raw", resolve(rawPath).toString(),
                    "summary", resolve(summaryPath).toString(),
                    "manifest", resolve(manifestPath).toString(),
                    "runnerScript", resolve(runnerScript).toString()));
        }
        return response;
    }

    private Map<String, Object> probeJava() {
        return Map.of("status", "UP", "version", System.getProperty("java.version"));
    }

    private Map<String, Object> probeMysql() {
        long started = System.nanoTime();
        try {
            Integer value = jdbc.queryForObject("SELECT 1", Integer.class);
            return probe("UP", elapsedMs(started), Map.of("result", value));
        } catch (Exception ex) {
            return probe("DOWN", elapsedMs(started), Map.of("error", rootMessage(ex)));
        }
    }

    private Map<String, Object> probeRedis() {
        long started = System.nanoTime();
        try {
            String pong = redis.execute((RedisCallback<String>) connection -> connection.ping());
            return probe("UP", elapsedMs(started), Map.of("response", pong == null ? "null" : pong));
        } catch (Exception ex) {
            return probe("DOWN", elapsedMs(started), Map.of("error", rootMessage(ex)));
        }
    }

    private Map<String, Object> probeSchema() {
        long started = System.nanoTime();
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() "
                            + "AND table_name IN ('tb_user_account','tb_login_session','tb_verification_code',"
                            + "'tb_rate_limit_event','tb_login_audit','tb_benchmark_run','tb_benchmark_result')",
                    Integer.class);
            boolean ok = count != null && count == 7;
            return probe(ok ? "UP" : "DEGRADED", elapsedMs(started), Map.of("expectedTables", 7,
                    "presentTables", count == null ? 0 : count));
        } catch (Exception ex) {
            return probe("DOWN", elapsedMs(started), Map.of("error", rootMessage(ex)));
        }
    }

    private Map<String, Object> probeResultDirectory() {
        Path path = resolve(rawPath).getParent();
        boolean exists = path != null && Files.isDirectory(path);
        boolean writable = exists && canWriteDirectory(path);
        return probe(exists && writable ? "UP" : "DEGRADED", 0.0,
                Map.of("path", path == null ? "" : path.toString(), "exists", exists, "writable", writable));
    }

    private boolean canWriteDirectory(Path path) {
        try {
            Path probe = Files.createTempFile(path, ".tokenbench-health-", ".tmp");
            Files.deleteIfExists(probe);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private Map<String, Object> probeRunner() {
        Path path = resolve(runnerScript);
        return probe(Files.isRegularFile(path) ? "UP" : "DEGRADED", 0.0,
                Map.of("path", path.toString(), "exists", Files.isRegularFile(path),
                        "active", experiments.isRunning()));
    }

    private Map<String, Object> probe(String status, double latencyMs, Map<String, ?> extra) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", status);
        result.put("latencyMs", latencyMs);
        result.putAll(extra);
        return result;
    }

    private Path resolve(String configured) {
        return Path.of(configured).toAbsolutePath().normalize();
    }

    private double elapsedMs(long started) {
        return Math.round((System.nanoTime() - started) / 10_000.0) / 100.0;
    }

    private String rootMessage(Exception ex) {
        Throwable current = ex;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
