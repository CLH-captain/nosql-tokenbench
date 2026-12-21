package com.example.tokenbench.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 只读 Explorer：Redis 严格限定在 ntb:v2: 前缀，MySQL 只展示 tb_ 表结构。 */
@RestController
@RequestMapping("/api/explorer")
@CrossOrigin
public class ExplorerController {

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final String keyPrefix;

    public ExplorerController(JdbcTemplate jdbc, StringRedisTemplate redis,
                              @Value("${storage.redis-key-prefix:ntb:v2:}") String keyPrefix) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.keyPrefix = keyPrefix;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview(@RequestParam(defaultValue = "50") int limit) {
        return Map.of("mysql", mysql(), "redis", redis(limit));
    }

    @GetMapping("/mysql")
    public Map<String, Object> mysql() {
        List<Map<String, Object>> tables = jdbc.queryForList(
                "SELECT table_name AS tableName, table_comment AS comment "
                        + "FROM information_schema.tables WHERE table_schema = DATABASE() "
                        + "AND table_name REGEXP '^tb_' ORDER BY table_name");
        for (Map<String, Object> table : tables) {
            String name = String.valueOf(table.get("tableName"));
            Long rowCount = jdbc.queryForObject("SELECT COUNT(*) FROM `" + quoteIdentifier(name) + "`", Long.class);
            table.put("rowCount", rowCount == null ? 0L : rowCount);
            List<Map<String, Object>> columns = jdbc.queryForList(
                    "SELECT column_name AS columnName, data_type AS dataType, is_nullable AS nullable, "
                            + "column_key AS columnKey, column_comment AS comment "
                            + "FROM information_schema.columns WHERE table_schema = DATABASE() "
                            + "AND table_name = ? ORDER BY ordinal_position", name);
            table.put("columns", columns);
        }
        return Map.of("database", "nosql_token_bench", "tables", tables);
    }

    /** 表名来自受限的 information_schema 查询，仍然转义标识符以保持 SQL 边界清晰。 */
    private String quoteIdentifier(String identifier) {
        return identifier.replace("`", "``");
    }

    @GetMapping("/redis")
    public Map<String, Object> redis(@RequestParam(defaultValue = "50") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        Set<String> keys = redis.keys(keyPrefix + "*");
        List<Map<String, Object>> rows = new ArrayList<>();
        if (keys != null) {
            keys.stream().sorted(Comparator.naturalOrder()).limit(safeLimit).forEach(key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("key", key);
                row.put("type", String.valueOf(redis.type(key)));
                row.put("ttlSeconds", redis.getExpire(key));
                row.put("category", category(key));
                rows.add(row);
            });
        }
        return Map.of("prefix", keyPrefix, "count", rows.size(), "keys", rows);
    }

    private String category(String key) {
        String relative = key.startsWith(keyPrefix) ? key.substring(keyPrefix.length()) : key;
        int separator = relative.indexOf(':');
        return separator < 0 ? relative : relative.substring(0, separator);
    }
}
