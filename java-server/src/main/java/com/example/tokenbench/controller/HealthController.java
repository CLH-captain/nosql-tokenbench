package com.example.tokenbench.controller;

import com.example.tokenbench.service.HealthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 本机故障定位接口，前端 Health 页和演示前置检查共用。 */
@RestController
@RequestMapping("/api/health")
@CrossOrigin
public class HealthController {

    private final HealthService health;

    public HealthController(HealthService health) {
        this.health = health;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return health.check(false);
    }

    @GetMapping("/details")
    public Map<String, Object> details() {
        return health.check(true);
    }

    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> ready() {
        Map<String, Object> result = health.check(true);
        boolean ready = "UP".equals(result.get("status"));
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(result);
    }
}
