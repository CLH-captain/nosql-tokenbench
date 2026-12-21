package com.example.tokenbench.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    @Value("${bench.raw-path:../python-loadtest/bench_raw.csv}")
    private String rawPath;

    @Value("${bench.summary-path:../python-loadtest/bench_summary.csv}")
    private String summaryPath;

    @Value("${bench.manifest-path:../python-loadtest/bench_manifest.json}")
    private String manifestPath;

    /** 返回汇总记录；没有汇总文件时返回原始记录，保留动态展示能力。 */
    @GetMapping("/results")
    public Map<String, Object> results() {
        return results(false);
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
