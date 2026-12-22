package com.example.tokenbench.controller;

import com.example.tokenbench.service.ExperimentService;
import com.example.tokenbench.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 前端 Experiment Lab 使用的本机实验生命周期 API。 */
@RestController
@RequestMapping("/api/experiments")
@CrossOrigin
public class ExperimentController {

    private final ExperimentService experiments;
    private final BenchResultController results;
    private final AuditService audits;

    public ExperimentController(ExperimentService experiments, BenchResultController results, AuditService audits) {
        this.experiments = experiments;
        this.results = results;
        this.audits = audits;
    }

    /** 返回实验批次索引，供总览按日期分页展示真实执行记录。 */
    @GetMapping
    public Map<String, Object> history(@RequestParam(defaultValue = "100") int limit) {
        return experiments.history(limit);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body) {
        try {
            Map<String, Object> response = experiments.start(body);
            audits.recordSystem("BENCHMARK_START", "SUCCESS", Map.of("runId", response.get("runId")));
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        } catch (IllegalStateException ex) {
            audits.recordSystem("BENCHMARK_START", "REJECTED", Map.of("message", ex.getMessage()));
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("status", "rejected", "message", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            audits.recordSystem("BENCHMARK_START", "REJECTED", Map.of("message", ex.getMessage()));
            return ResponseEntity.badRequest().body(Map.of("status", "rejected", "message", ex.getMessage()));
        }
    }

    @GetMapping("/{runId}")
    public Map<String, Object> status(@PathVariable String runId) {
        return experiments.status(runId);
    }

    @PostMapping("/{runId}/cancel")
    public Map<String, Object> cancel(@PathVariable String runId) {
        return experiments.cancel(runId);
    }

    @GetMapping("/{runId}/results")
    public Map<String, Object> summary(@PathVariable String runId) {
        return filterResult(runId, results.results(false));
    }

    @GetMapping("/{runId}/raw")
    public Map<String, Object> raw(@PathVariable String runId,
                                   @RequestParam(defaultValue = "200") int limit) {
        Map<String, Object> response = filterResult(runId, results.results(true));
        Object rows = response.get("rows");
        if (rows instanceof List<?> list && list.size() > limit && limit > 0) {
            response.put("rows", list.subList(0, limit));
        }
        return response;
    }

    private Map<String, Object> filterResult(String runId, Map<String, Object> source) {
        Object rowsValue = source.get("rows");
        List<?> rows = rowsValue instanceof List<?> list ? list : List.of();
        List<Object> filtered = rows.stream()
                .filter(row -> row instanceof Map<?, ?> map && runId.equals(String.valueOf(map.get("run_id"))))
                .map(row -> (Object) row)
                .toList();
        Map<String, Object> response = new LinkedHashMap<>(source);
        response.put("runId", runId);
        response.put("rows", filtered);
        response.put("count", filtered.size());
        return response;
    }
}
