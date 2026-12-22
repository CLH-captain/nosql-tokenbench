package com.example.tokenbench.controller;

import org.springframework.dao.DataAccessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 压测结果查询接口，供 Vue3 前端轮询做动态展示。
 *
 * v2.1 优先读 bench_summary.csv；正式统计尚未汇总时，回退到 bench_raw.csv。
 * 这样前端可以在实验运行中先看到原始记录，完成后自动切换到正式汇总口径。
 */
@RestController
@RequestMapping("/api/bench")
@CrossOrigin
public class BenchResultController {

    private static final Set<Integer> OVERVIEW_HISTORY_LEVELS = Set.of(10, 50, 100, 200, 400, 600);

    private final JdbcTemplate jdbc;

    @Value("${bench.raw-path:../python-loadtest/bench_raw.csv}")
    private String rawPath;

    @Value("${bench.summary-path:../python-loadtest/bench_summary.csv}")
    private String summaryPath;

    @Value("${bench.manifest-path:../python-loadtest/bench_manifest.json}")
    private String manifestPath;

    public BenchResultController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 返回汇总记录；没有汇总文件时返回原始记录，保留动态展示能力。 */
    @GetMapping("/results")
    public Map<String, Object> results(
            @RequestParam(defaultValue = "false") boolean includeHistory,
            @RequestParam(defaultValue = "verify") String operation) {
        Map<String, Object> response = results(false);
        if (includeHistory) {
            response.put("historyRows", historyRows(operation, response.get("rows")));
        }
        return response;
    }

    /** 内部供 ExperimentController 指定读取汇总或原始层。 */
    public Map<String, Object> results(boolean forceRaw) {
        Path summary = resolve(summaryPath,
                "../python-loadtest/bench_summary.csv",
                "python-loadtest/bench_summary.csv");
        Path raw = resolve(rawPath,
                "../python-loadtest/bench_raw.csv",
                "python-loadtest/bench_raw.csv");
        Path selected = !forceRaw && Files.exists(summary) ? summary : raw;
        String source = !forceRaw && Files.exists(summary) ? "summary" : (Files.exists(raw) ? "raw" : "none");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("source", source);
        response.put("summaryPath", summary.toAbsolutePath().toString());
        response.put("rawPath", raw.toAbsolutePath().toString());

        if (!Files.exists(selected)) {
            response.put("exists", false);
            response.put("rows", List.of());
            response.put("updatedAt", null);
            response.put("message", "未找到压测结果文件，请先运行实验执行器");
            return response;
        }

        try {
            List<Map<String, Object>> rows = readCsv(selected);
            FileTime fileTime = Files.getLastModifiedTime(selected);
            response.put("exists", true);
            response.put("rows", rows);
            response.put("updatedAt", fileTime.toMillis());
            response.put("count", rows.size());
            response.put("manifestPath", resolve(manifestPath,
                    "../python-loadtest/bench_manifest.json",
                    "python-loadtest/bench_manifest.json").toAbsolutePath().toString());
            return response;
        } catch (IOException ex) {
            response.put("exists", true);
            response.put("rows", List.of());
            response.put("updatedAt", null);
            response.put("message", "读取压测结果失败: " + ex.getMessage());
            return response;
        }
    }

    /** 按实验批次从 MySQL 读取正式结果，避免历史批次依赖当前 CSV 文件。 */
    public Map<String, Object> resultsForRun(String runId) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("source", "mysql-history");
        response.put("runId", runId);
        try {
            List<Map<String, Object>> rawRows = jdbc.queryForList(
                    "SELECT run_id, backend, operation, concurrency, repeat_index, phase, total_requests, "
                            + "success_requests, qps, avg_ms, p50_ms, p95_ms, p99_ms, max_ms, errors, error_rate, "
                            + "token_pool_size, renewal_requests, renewal_success_requests, renewal_failed_requests, "
                            + "renewal_rate, renewal_p99_ms "
                            + "FROM tb_benchmark_result "
                            + "WHERE run_id = ? AND LOWER(phase) = 'formal' "
                            + "ORDER BY operation, backend, concurrency, repeat_index",
                    runId);
            Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
            for (Map<String, Object> row : rawRows) {
                String key = rowKey(row.get("backend"), row.get("operation"), null, row.get("concurrency"));
                grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
            }
            List<Map<String, Object>> summaryRows = grouped.values().stream()
                    .map(this::historySummary)
                    .toList();
            response.put("exists", !summaryRows.isEmpty());
            response.put("rows", summaryRows);
            response.put("count", summaryRows.size());
            response.put("rawCount", rawRows.size());
            return response;
        } catch (DataAccessException ignored) {
            response.put("exists", false);
            response.put("rows", List.of());
            response.put("count", 0);
            response.put("message", "未找到该实验批次的正式结果");
            return response;
        }
    }

    /**
     * 当最新结果只覆盖高并发档位时，补充数据库中最近一次成功正式测量的缺失档位。
     * 当前结果始终优先，历史档位只用于让总览保留连续的 10～2000 并发坐标，不覆盖最新结论。
     */
    private List<Map<String, Object>> historyRows(String operation, Object currentRowsValue) {
        String targetOperation = Set.of("verify", "rate_limit", "code_verify").contains(operation)
                ? operation : "verify";
        Set<String> currentKeys = new HashSet<>();
        if (currentRowsValue instanceof List<?> rows) {
            for (Object value : rows) {
                if (value instanceof Map<?, ?> row) {
                    currentKeys.add(rowKey(row.get("backend"), row.get("operation"), row.get("op"), row.get("concurrency")));
                }
            }
        }

        List<Map<String, Object>> rawRows;
        try {
            rawRows = jdbc.queryForList(
                    "SELECT r.run_id, r.backend, r.operation, r.concurrency, r.repeat_index, "
                            + "r.qps, r.avg_ms, r.p50_ms, r.p95_ms, r.p99_ms, r.error_rate, "
                            + "r.renewal_requests, r.renewal_success_requests, r.renewal_failed_requests, "
                            + "r.renewal_rate, r.renewal_p99_ms "
                            + "FROM tb_benchmark_result r "
                            + "JOIN tb_benchmark_run b ON b.run_id = r.run_id "
                            + "WHERE b.status = 'SUCCEEDED' AND LOWER(r.phase) = 'formal' AND r.operation = ? "
                            + "ORDER BY COALESCE(b.finished_at, b.created_at) DESC, r.run_id DESC, "
                            + "r.backend, r.concurrency, r.repeat_index",
                    targetOperation);
        } catch (DataAccessException ignored) {
            return List.of();
        }

        Map<String, String> selectedRun = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> row : rawRows) {
            if (!OVERVIEW_HISTORY_LEVELS.contains(integerValue(row.get("concurrency")))) {
                continue;
            }
            String key = rowKey(row.get("backend"), row.get("operation"), null, row.get("concurrency"));
            if (currentKeys.contains(key)) {
                continue;
            }
            String runId = String.valueOf(row.getOrDefault("run_id", ""));
            String chosenRun = selectedRun.get(key);
            if (chosenRun == null) {
                selectedRun.put(key, runId);
                grouped.put(key, new ArrayList<>());
                chosenRun = runId;
            }
            if (chosenRun.equals(runId)) {
                grouped.get(key).add(row);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        grouped.values().forEach(rows -> {
            if (!rows.isEmpty()) {
                result.add(historySummary(rows));
            }
        });
        result.sort(Comparator
                .comparingInt((Map<String, Object> row) -> integerValue(row.get("concurrency")))
                .thenComparing(row -> String.valueOf(row.getOrDefault("backend", ""))));
        return result;
    }

    private Map<String, Object> historySummary(List<Map<String, Object>> rows) {
        Map<String, Object> first = rows.get(0);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("run_id", first.get("run_id"));
        summary.put("backend", first.get("backend"));
        summary.put("operation", first.get("operation"));
        summary.put("concurrency", integerValue(first.get("concurrency")));
        summary.put("repetitions", rows.size());
        summary.put("qps_median", median(rows, "qps"));
        summary.put("qps_min", minimum(rows, "qps"));
        summary.put("qps_max", maximum(rows, "qps"));
        summary.put("avg_ms_median", median(rows, "avg_ms"));
        summary.put("p50_ms_median", median(rows, "p50_ms"));
        summary.put("p95_ms_median", median(rows, "p95_ms"));
        summary.put("p99_ms_median", median(rows, "p99_ms"));
        summary.put("error_rate_max", maximum(rows, "error_rate"));
        summary.put("renewal_requests_median", median(rows, "renewal_requests"));
        summary.put("renewal_success_requests_median", median(rows, "renewal_success_requests"));
        summary.put("renewal_failed_requests_median", median(rows, "renewal_failed_requests"));
        summary.put("renewal_rate_median", median(rows, "renewal_rate"));
        summary.put("renewal_success_rate_median", medianRatio(rows, "renewal_success_requests", "renewal_requests"));
        summary.put("renewal_p99_ms_median", median(rows, "renewal_p99_ms"));
        summary.put("renewal_failure_rate_max", maximumRatio(rows, "renewal_failed_requests", "renewal_requests"));
        summary.put("formal_sample_count", rows.size());
        summary.put("success", "True");
        summary.put("data_source", "historical formal median");
        return summary;
    }

    private String rowKey(Object backend, Object operation, Object op, Object concurrency) {
        String selectedOperation = operation == null ? String.valueOf(op) : String.valueOf(operation);
        return String.valueOf(backend).toLowerCase() + "|" + selectedOperation.toLowerCase()
                + "|" + integerValue(concurrency);
    }

    private double median(List<Map<String, Object>> rows, String field) {
        List<Double> values = rows.stream().map(row -> numberValue(row.get(field)))
                .sorted().toList();
        if (values.isEmpty()) {
            return 0d;
        }
        int middle = values.size() / 2;
        return values.size() % 2 == 0
                ? (values.get(middle - 1) + values.get(middle)) / 2d
                : values.get(middle);
    }

    private double minimum(List<Map<String, Object>> rows, String field) {
        return rows.stream().mapToDouble(row -> numberValue(row.get(field))).min().orElse(0d);
    }

    private double maximum(List<Map<String, Object>> rows, String field) {
        return rows.stream().mapToDouble(row -> numberValue(row.get(field))).max().orElse(0d);
    }

    private double medianRatio(List<Map<String, Object>> rows, String numerator, String denominator) {
        List<Map<String, Object>> ratios = rows.stream().map(row -> {
            Map<String, Object> ratio = new LinkedHashMap<>();
            double base = numberValue(row.get(denominator));
            ratio.put("value", base <= 0 ? 0d : numberValue(row.get(numerator)) / base);
            return ratio;
        }).toList();
        return median(ratios, "value");
    }

    private double maximumRatio(List<Map<String, Object>> rows, String numerator, String denominator) {
        return rows.stream().mapToDouble(row -> {
            double base = numberValue(row.get(denominator));
            return base <= 0 ? 0d : numberValue(row.get(numerator)) / base;
        }).max().orElse(0d);
    }

    private int integerValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private double numberValue(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return 0d;
        }
    }

    /** 清空 v2.1 的结果产物，legacy bench_result.csv 不会被删除。 */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        List<Path> files = List.of(
                resolve(rawPath, "../python-loadtest/bench_raw.csv", "python-loadtest/bench_raw.csv"),
                resolve(summaryPath, "../python-loadtest/bench_summary.csv", "python-loadtest/bench_summary.csv"),
                resolve(manifestPath, "../python-loadtest/bench_manifest.json", "python-loadtest/bench_manifest.json"));
        int deleted = 0;
        try {
            for (Path file : files) {
                if (Files.exists(file)) {
                    Files.delete(file);
                    deleted++;
                }
            }
            return Map.of("ok", true, "deletedFiles", deleted, "message", "已清空 v2.1 压测结果");
        } catch (IOException ex) {
            return Map.of("ok", false, "deletedFiles", deleted, "message", ex.getMessage());
        }
    }

    private Path resolve(String configured, String... fallbacks) {
        List<String> candidates = new ArrayList<>();
        candidates.add(configured);
        candidates.addAll(List.of(fallbacks));
        for (String candidate : candidates) {
            Path path = Path.of(candidate);
            if (Files.exists(path)) {
                return path;
            }
        }
        return Path.of(configured);
    }

    private List<Map<String, Object>> readCsv(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (lines.isEmpty()) {
            return rows;
        }

        List<String> header = parseCsvLine(lines.get(0).replace("\uFEFF", ""));
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            List<String> columns = parseCsvLine(lines.get(i));
            Map<String, Object> row = new LinkedHashMap<>();
            for (int j = 0; j < header.size() && j < columns.size(); j++) {
                row.put(header.get(j).trim(), parseValue(header.get(j).trim(), columns.get(j).trim()));
            }
            rows.add(row);
        }
        return rows;
    }

    /** 轻量 RFC4180 解析，避免摘要字段中出现逗号时错位。 */
    private List<String> parseCsvLine(String line) {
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

    private Object parseValue(String key, String value) {
        if (value.isEmpty()) {
            return value;
        }
        if (key.equals("concurrency") || key.equals("total") || key.equals("total_requests")
                || key.equals("success_requests") || key.equals("errors") || key.equals("repeat_index")) {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                return value;
            }
        }
        if (key.equals("backend") || key.equals("op") || key.equals("operation") || key.equals("phase")) {
            return value;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }
}
