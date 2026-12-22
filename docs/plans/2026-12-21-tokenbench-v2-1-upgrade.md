# TokenBench v2.1 升级实施计划

> 历史实施计划：本文记录早期 v2.1 拆分方案，部分默认参数和 `create/verify` 表述已被最终统一登录认证阶段设计替代。当前实现和汇报以 [实验设计](../../EXPERIMENT_DESIGN.md)、[正式压测报告](../../FORMAL_BENCHMARK_REPORT.md) 以及根目录 `UPGRADE_CHANGELOG.md` 的 `CHG-BENCH-029` 为准。

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans` to implement this plan task-by-task. Each task ends with an independent verification gate.

**Goal:** 在当前 Vue 工作台和旧版 Token 对比工程的基础上，完成一个可现场配置、可真实执行、可解释 Redis/MySQL 能力边界的 TokenBench v2.1 系统，同时保留旧 MySQL 对照、健康诊断、双层结果文件和完整升级日志。

**Implementation note (2026-12-21):** 初始计划曾按较重的 `10,000 请求 × 3 次重复 × 5,000 预热`估算。根据本机资源和用户“能对比即可”的要求，最终可执行默认值收敛为每档 `2,000` 个正式请求、`2` 次重复、每个后端 `1,000` 个预热 Token；并发档位、双后端、业务操作和结果文件契约保持不变。最终批次与实际指标以 `docs/FORMAL_BENCHMARK_REPORT.md` 为准。

**Architecture:** Java Spring Boot 负责真实业务 API、双后端存储路由、健康诊断和实验进程管理；Python 只通过 HTTP 调用 Java，不直连数据库，负责预热、并发压测、原始结果和汇总结果；Vue 负责工作台、实验配置、进度、数据库 Explorer、API Console 和结果可视化。MySQL 与 Redis 在同一个 Java 服务中同时可用，业务请求显式携带 `backend=mysql|redis`，不再通过重启服务切换后端。

**Tech Stack:** Java 21, Spring Boot 3.5.x, Spring JDBC, Spring Data Redis, MySQL 8.0, Redis 7.x, Python 3.10+, aiohttp, matplotlib, Vue 3, Vite, SVG/CSS visualization.

## Global Constraints

- 项目根目录：`D:\文档\NoSQL数据库技术\NoSQL_Final_work\高级数据库期末大作业`。
- 正式 MySQL 数据库名称固定为 `nosql_token_bench`，旧的 `token_bench` 只作为历史数据，不作为 v2.1 数据源。
- MySQL 正式表名统一使用 `tb_` 前缀，避免与本机其他项目冲突。
- Redis 正式 Key 前缀固定为 `ntb:v2:`，所有 Explorer 查询必须限制在该前缀下。
- Redis 与 MySQL 的 benchmark 请求使用同一套 Java 业务链路和同一个 HMAC 校验逻辑，唯一受控变量是 `backend`。
- benchmark 只保留一个正式口径：安全校验链路，即 Token HMAC 校验通过后再查询存储；不在页面增加 `benchmark/secure` 模式切换。
- 预热 Token 保留，但所有 `phase=warmup` 记录不进入正式汇总；正式统计只使用 `phase=formal`。
- 正式结果文件固定为 `bench_raw.csv`、`bench_summary.csv` 和 `bench_manifest.json`；旧 `bench_result.csv` 保留为 legacy 文件，不继续追加正式结果。
- 并发档位固定为 `[1, 10, 50, 100, 200, 500]`；当前默认每档每个操作 2,000 请求、2 次正式重复、每个后端 1,000 个预热 Token。
- 同一时间只允许运行一个实验，避免本机 Java、MySQL、Redis、Python 相互抢占资源导致结果不可解释。
- 前端页面保持 Hermes-inspired 视觉基线：白色网格工作区、黑色小范围重点卡、细边框、少圆角、等宽状态文字；不再引入大面积黑色容器。
- 所有真实压测结果、接口错误、数据库结构变化和视觉变化都必须追加到 `UPGRADE_CHANGELOG.md`，不能只口头说明。
- 本计划只准备后续工作，不执行下面尚未完成的任务；当前已完成的 Vue 壳层和 Overview 作为基线保留。

---

## 现状与迁移边界

当前工程已经完成：

- `frontend/src/App.vue`、`AppShell.vue`、`OverviewPage.vue`、`ThroughputChart.vue` 和 `previewData.js`：正式 Vue 工作台壳层与 Overview 已落地；
- `frontend/src/style.css`：v2.1 视觉系统和响应式规则已落地；
- `frontend/design-preview.html`：继续作为视觉参考稿保留；
- `java-server`：仍是旧版单后端 `storage.type` 条件 Bean；
- `schema.sql`：仍创建旧数据库 `token_bench` 和单表 `login_token`；
- `BenchResultController`：仍直接解析单层 `bench_result.csv`；
- `bench.py`：仍只接受一个 backend 标签，不能一次实验完整管理两个后端；
- 前端其他四页目前是结构占位，不调用真实接口。

迁移时不直接删除旧代码和旧结果：先建立 v2.1 新结构，通过 build、单元测试、健康检查和小规模 smoke test 后，再把旧入口标为 legacy。旧 `design-preview.html` 和 `bench_result.csv` 可用于回溯，不作为新演示数据。

## 数据与接口总契约

### MySQL 表结构

正式 schema 使用以下表：

| 表名 | 用途 | 关键字段 |
|---|---|---|
| `tb_user_account` | 自拟业务用户 | `user_id`, `username`, `status`, `created_at` |
| `tb_login_session` | MySQL 会话持久化 | `session_id`, `token_hash`, `user_id`, `device`, `issued_at`, `expires_at`, `revoked_at` |
| `tb_verification_code` | 验证码业务 | `id`, `user_id`, `scene`, `code_hash`, `expires_at`, `used_at` |
| `tb_rate_limit_event` | 限流窗口记录 | `id`, `subject_key`, `route`, `window_start`, `request_count`, `blocked_count` |
| `tb_login_audit` | 业务审计 | `id`, `user_id`, `backend`, `action`, `result`, `request_id`, `created_at`, `detail_json` |
| `tb_benchmark_run` | 实验批次元数据 | `run_id`, `status`, `config_json`, `started_at`, `finished_at`, `output_dir`, `error_message` |
| `tb_benchmark_result` | 实验原始/汇总结果索引 | `run_id`, `backend`, `operation`, `concurrency`, `repeat_index`, `phase`, `qps`, `p95_ms`, `p99_ms`, `errors` |

### Redis Key 设计

```text
ntb:v2:session:{tokenHash}                    String JSON, TTL 7200s
ntb:v2:user_sessions:{userId}                Sorted Set, score=expiresAt
ntb:v2:verify:{scene}:{userId}               String codeHash, TTL 300s
ntb:v2:rate:{route}:{subjectKey}             String counter, TTL 60s
ntb:v2:bench:{runId}:progress                Hash, experiment progress only
```

`session`、`verify`、`rate` 这三个业务 Key 必须在 Explorer 中可展示；benchmark 进度 Key 只供实验执行器读取，不放入业务数据列表。

### 业务接口

```http
POST /api/auth/session/create
Content-Type: application/json

{"backend":"redis","userId":10001,"device":"web-chrome"}
```

返回：

```json
{"requestId":"req_xxx","backend":"redis","sessionId":"sess_xxx","token":"...","expiresAt":1770000000000,"ttlSeconds":7200}
```

```http
POST /api/auth/session/verify
Content-Type: application/json

{"backend":"redis","token":"..."}
```

返回：

```json
{"requestId":"req_xxx","backend":"redis","valid":true,"userId":10001,"expiresAt":1770000000000,"lookupMs":1.2}
```

其他业务接口：

- `POST /api/auth/session/revoke`：撤销会话；
- `POST /api/auth/verification/send`：生成并保存指定场景的验证码；
- `POST /api/auth/verification/verify`：校验验证码并标记使用；
- `POST /api/auth/rate-limit/check`：执行窗口计数并返回 `allowed`, `remaining`, `resetAt`。

### 健康接口

- `GET /api/health/summary`：返回整体状态、active/default backend、各组件延迟和实验执行状态；
- `GET /api/health/details`：返回 Java、MySQL、Redis、schema、结果目录和 runner 的逐项诊断；
- `GET /api/health/ready`：所有必须组件正常时返回 HTTP 200，否则返回 HTTP 503。

### 实验接口

```json
POST /api/experiments
{
  "operations":["create","verify"],
  "backends":["mysql","redis"],
  "concurrency":[1,10,50,100,200,500],
  "requestsPerLevel":10000,
  "repetitions":3,
  "warmupTokens":5000,
  "excludeWarmup":true
}
```

- `POST /api/experiments`：返回 HTTP 202 和 `runId`；
- `GET /api/experiments/{runId}`：返回 `queued|running|succeeded|failed|cancelled`、当前 backend、operation、完成百分比和日志路径；
- `GET /api/experiments/{runId}/results`：返回该批次的 summary 结果；
- `GET /api/experiments/{runId}/raw?limit=200`：返回该批次原始记录；
- `POST /api/experiments/{runId}/cancel`：只允许取消当前正在运行的本地进程。

### 结果文件字段

`bench_raw.csv` 固定字段：

```text
run_id,started_at,backend,operation,concurrency,repeat_index,phase,
total_requests,success_requests,duration_ms,qps,avg_ms,min_ms,p50_ms,
p95_ms,p99_ms,max_ms,errors,error_rate,token_pool_size,client_host
```

`bench_summary.csv` 固定字段：

```text
run_id,backend,operation,concurrency,repetitions,
qps_median,qps_min,qps_max,avg_ms_median,p50_ms_median,
p95_ms_median,p99_ms_median,error_rate_max,formal_sample_count,success
```

`bench_manifest.json` 必须记录：实验配置、开始/结束时间、机器名、Python 版本、Java 服务版本、Redis/MySQL 连接目标、结果文件路径、是否排除预热、失败原因。

---

## Task 1: 固化实验设计和全局配置

**Files:**

- Create: `docs/EXPERIMENT_DESIGN.md`
- Modify: `java-server/src/main/resources/application.yml`
- Modify: `README.md`
- Modify: `UPGRADE_CHANGELOG.md`

**Interfaces:**

- Produces: 统一的实验配置、结果文件路径、TTL 和 Key 前缀约定；
- Consumes: 本计划中的接口、表结构和 benchmark 字段定义。

- [ ] **Step 1: 写入实验设计文档**

在 `docs/EXPERIMENT_DESIGN.md` 固定以下配置，不再让前端、Python、Java 各自写一套默认值：

```yaml
backend_compare: [mysql, redis]
operations: [create, verify]
concurrency: [1, 10, 50, 100, 200, 500]
requests_per_level: 10000
repetitions: 3
warmup_tokens: 5000
exclude_warmup: true
verify_pipeline: hmac_then_storage_lookup
session_ttl_seconds: 7200
verification_code_ttl_seconds: 300
rate_limit_window_seconds: 60
```

- [ ] **Step 2: 更新 `application.yml`**

将旧 `storage.type` 方案改成：

```yaml
storage:
  default-backend: redis
  redis-key-prefix: ntb:v2:
  session-ttl-seconds: 7200
  verification-code-ttl-seconds: 300

bench:
  raw-path: ../python-loadtest/bench_raw.csv
  summary-path: ../python-loadtest/bench_summary.csv
  manifest-path: ../python-loadtest/bench_manifest.json
  run-log-dir: ../python-loadtest/runs
  python-command: python
  runner-script: ../python-loadtest/runner.py
```

保留数据库密码和 Redis 密码的环境变量读取方式，不把密码写进仓库。

- [ ] **Step 3: 更新 README 和升级日志**

README 必须说明：v2.1 同时连接 MySQL/Redis，benchmark 请求通过 `backend` 参数选择后端，不需要编辑配置并重启 Java。`UPGRADE_CHANGELOG.md` 追加 `DEC-PLAN-001`，记录这份计划的冻结时间、取舍和未执行边界。

- [ ] **Step 4: 检查配置文本**

运行：

```powershell
rg -n "token_bench|storage\.type|bench_result\.csv|redis-key-prefix|bench_raw\.csv|bench_summary\.csv" docs README.md java-server/src/main/resources/application.yml
```

预期：旧配置只出现在 legacy 说明，新配置字段全部出现且路径一致。

---

## Task 2: 创建 `nosql_token_bench` 数据库、表和可重复种子数据

**Files:**

- Create: `database/mysql/001_schema.sql`
- Create: `database/mysql/002_seed.sql`
- Create: `tools/seed_data.py`
- Modify: `java-server/src/main/resources/schema.sql`
- Modify: `UPGRADE_CHANGELOG.md`

**Interfaces:**

- Produces: `nosql_token_bench`、7 张 `tb_` 表、可重复业务种子数据；
- Consumes: Task 1 的表名、TTL 和业务对象约定。

- [ ] **Step 1: 编写幂等 schema**

`database/mysql/001_schema.sql` 使用 `CREATE DATABASE IF NOT EXISTS nosql_token_bench` 和 `CREATE TABLE IF NOT EXISTS`，不得默认执行 `DROP TABLE`。表至少包含以下字段和索引：

```sql
CREATE DATABASE IF NOT EXISTS nosql_token_bench
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE nosql_token_bench;

CREATE TABLE IF NOT EXISTS tb_login_session (
  session_id  CHAR(36)     NOT NULL,
  token_hash  CHAR(64)     NOT NULL,
  user_id     BIGINT       NOT NULL,
  device      VARCHAR(64)  NOT NULL,
  issued_at   DATETIME(3)  NOT NULL,
  expires_at  DATETIME(3)  NOT NULL,
  revoked_at  DATETIME(3)  NULL,
  last_seen_at DATETIME(3) NULL,
  PRIMARY KEY (session_id),
  UNIQUE KEY uk_tb_session_token_hash (token_hash),
  KEY idx_tb_session_user_expire (user_id, expires_at),
  KEY idx_tb_session_expire (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

其余 6 张表按“数据与接口总契约”创建，并为 `backend`, `operation`, `concurrency`, `run_id` 建立查询索引。

- [ ] **Step 2: 写入最小种子数据**

`002_seed.sql` 插入 20 个固定演示用户，用户名使用 `demo_user_0001` 到 `demo_user_0020`，使用 `INSERT ... ON DUPLICATE KEY UPDATE` 保证重复执行不会报错。

- [ ] **Step 3: 编写 API 驱动的扩展种子脚本**

`tools/seed_data.py` 通过 Java API 分别向 MySQL 和 Redis 创建 5,000 个 Token，命令固定为：

```powershell
python tools/seed_data.py --base-url http://127.0.0.1:8080 --users 5000 --backends mysql redis
```

脚本输出 `seed_manifest.json`，记录数量、开始/结束时间和各 backend 成功/失败数；不直接连接 MySQL 或 Redis，避免种子逻辑绕过业务链路。

- [ ] **Step 4: 保留旧 schema 入口但切到新库**

修改 `java-server/src/main/resources/schema.sql`，使 README 中的旧命令仍然可用，但内容指向 `database/mysql/001_schema.sql` 的同一套 `nosql_token_bench` 结构。旧 `login_token` 不再是 v2.1 正式表。

- [ ] **Step 5: 验证 schema 和种子数据**

运行：

```powershell
mysql -uroot -p < database/mysql/001_schema.sql
mysql -uroot -p nosql_token_bench < database/mysql/002_seed.sql
mysql -uroot -p -e "SELECT DATABASE(); SHOW TABLES; SELECT COUNT(*) FROM tb_user_account;"
```

预期：数据库为 `nosql_token_bench`，出现 7 张 `tb_` 表，演示用户数量为 20。

---

## Task 3: 将 Java 存储层改为双后端路由

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/store/BackendType.java`
- Create: `java-server/src/main/java/com/example/tokenbench/store/SessionRecord.java`
- Create: `java-server/src/main/java/com/example/tokenbench/store/TokenStoreRouter.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/store/TokenStore.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/store/MysqlTokenStore.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/store/RedisTokenStore.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/service/TokenService.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/controller/TokenController.java`
- Modify: `java-server/src/main/resources/application.yml`
- Create: `java-server/src/test/java/com/example/tokenbench/service/TokenServiceTest.java`

**Interfaces:**

- Consumes: `BackendType`, `SessionRecord`, `TokenStoreRouter`；
- Produces: `TokenService.createToken(long userId, String device, BackendType backend)` 和 `TokenService.verifyToken(String token, BackendType backend)`；
- Produces: `/token/info?backend=mysql|redis` 兼容接口，供 Python 启动检查。

- [ ] **Step 1: 定义后端枚举和记录对象**

```java
public enum BackendType {
    MYSQL, REDIS;

    public static BackendType parse(String value) {
        return value == null ? REDIS : valueOf(value.trim().toUpperCase());
    }
}

public record SessionRecord(
        String sessionId,
        String tokenHash,
        long userId,
        String device,
        long issuedAt,
        long expiresAt,
        boolean revoked
) {}
```

- [ ] **Step 2: 改造存储接口和路由**

`TokenStore` 统一提供 `save`, `find`, `revoke`, `backend`, `ping`；`TokenStoreRouter` 构造函数注入两个实现并用 `EnumMap<BackendType, TokenStore>` 保存。找不到 backend 时抛出带 backend 名称的 `IllegalArgumentException`，Controller 将其转换成 HTTP 400。

- [ ] **Step 3: 同时注册 MySQL 和 Redis 实现**

移除 `@ConditionalOnProperty(name="storage.type")`，让两种 Store 同时创建。MySQL 使用 `tb_login_session`；Redis 使用 `ntb:v2:session:{tokenHash}` 和 `ntb:v2:user_sessions:{userId}`。TTL 统一读取 `storage.session-ttl-seconds`。

- [ ] **Step 4: 统一安全校验链路**

`TokenService.verifyToken` 必须按以下顺序执行：解析 token、验证 HMAC-SHA256、计算 token hash、按请求 backend 查询、检查过期/撤销状态。MySQL 和 Redis 只替换最后一步，禁止其中一个 backend 绕过 HMAC。

- [ ] **Step 5: 保持旧 `/token/*` 兼容并增加 backend 参数**

```text
POST /token/create?userId=10001&device=web&backend=mysql
POST /token/verify?backend=redis        body={"token":"..."}
GET  /token/info?backend=redis
```

旧请求不传 backend 时使用 `storage.default-backend`。新的正式业务接口在 Task 4 中使用 `/api/auth/*`。

- [ ] **Step 6: 编写单元测试**

至少覆盖：backend 路由、无效 backend、HMAC 错误不访问 Store、有效 Token 查询正确 backend、过期 Token 返回 invalid。运行：

```powershell
cd java-server
mvn test
```

预期：所有测试通过，且不要求本机 Redis/MySQL 在线。

---

## Task 4: 实现会话、验证码、限流和审计业务模块

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/auth/AuthSessionController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/auth/AuthSessionService.java`
- Create: `java-server/src/main/java/com/example/tokenbench/verification/VerificationController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/verification/VerificationService.java`
- Create: `java-server/src/main/java/com/example/tokenbench/ratelimit/RateLimitController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/ratelimit/RateLimitService.java`
- Create: `java-server/src/main/java/com/example/tokenbench/audit/AuditService.java`
- Create/Modify: `java-server/src/main/java/com/example/tokenbench/store/VerificationStore.java`
- Create/Modify: `java-server/src/main/java/com/example/tokenbench/store/RateLimitStore.java`
- Create: `java-server/src/test/java/com/example/tokenbench/auth/AuthSessionServiceTest.java`
- Modify: `UPGRADE_CHANGELOG.md`

**Interfaces:**

- Consumes: Task 3 的 `TokenStoreRouter` 和 HMAC 统一链路；
- Produces: `/api/auth/session/*`, `/api/auth/verification/*`, `/api/auth/rate-limit/check`；
- Produces: `AuditService.record(requestId, userId, backend, action, result, detail)`。

- [ ] **Step 1: 实现会话 API**

`AuthSessionService.create` 生成 sessionId、Token、hash 和 expiresAt；MySQL 写 `tb_login_session`，Redis 写对应 String + Sorted Set。`verify` 调用 Task 3 的安全链路；`revoke` 删除/标记撤销，并从 Redis user_sessions Sorted Set 移除。

- [ ] **Step 2: 实现验证码 API**

验证码使用 6 位数字，数据库和 Redis 只保存 SHA-256(code)，不保存明文；Redis TTL 300 秒，MySQL 使用 `expires_at` 查询。仅在本地演示响应中返回 `debugCode`，并在响应字段标记 `previewOnly=true`，benchmark 不调用验证码接口。

- [ ] **Step 3: 实现限流 API**

Redis 使用 `INCR + EXPIRE`，MySQL 使用 `tb_rate_limit_event` 的窗口记录；响应固定包含 `allowed`, `current`, `limit`, `remaining`, `resetAt`, `backend`。窗口算法使用固定窗口，避免在课程演示中引入多种限流算法。

- [ ] **Step 4: 增加审计但隔离 benchmark 变量**

真实业务 API 写入 `tb_login_audit`；benchmark API 不对每个请求同步写审计，避免把审计 IO 变成 MySQL/Redis 对比的额外变量。benchmark 仍执行同一 Token HMAC + backend lookup 链路。

- [ ] **Step 5: 编写业务单元测试**

测试会话创建/校验/撤销、验证码过期/重复使用、限流达到上限、审计字段完整性。运行：

```powershell
cd java-server
mvn test
```

---

## Task 5: 实现健康诊断接口和本机问题定位信息

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/health/HealthController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/health/HealthService.java`
- Create: `java-server/src/main/java/com/example/tokenbench/health/HealthSnapshot.java`
- Modify: `java-server/src/main/resources/application.yml`
- Create: `java-server/src/test/java/com/example/tokenbench/health/HealthServiceTest.java`

**Interfaces:**

- Consumes: `JdbcTemplate`, `StringRedisTemplate`, `TokenStoreRouter`, `ExperimentRunnerService`；
- Produces: `/api/health/summary`, `/api/health/details`, `/api/health/ready`。

- [ ] **Step 1: 统一诊断响应**

响应结构固定为：

```json
{
  "status":"UP",
  "checkedAt":"2026-12-21T08:30:00+08:00",
  "activeBackend":"redis",
  "components":[
    {"name":"java","status":"UP","latencyMs":0.2,"detail":"Spring Boot ready"},
    {"name":"mysql","status":"UP","latencyMs":3.1,"detail":"nosql_token_bench"},
    {"name":"redis","status":"UP","latencyMs":1.2,"detail":"ntb:v2: prefix ready"},
    {"name":"experiment-runner","status":"IDLE","latencyMs":0,"detail":"no active run"}
  ]
}
```

- [ ] **Step 2: 实现只读检查**

MySQL 执行 `SELECT 1` 和表数量查询；Redis 执行 `PING` 和 `DBSIZE`；结果目录检查 `bench_raw.csv`, `bench_summary.csv`, `bench_manifest.json` 是否可读；runner 返回当前进程状态。任何单项失败都写清楚 `detail`，不能只返回 `DOWN`。

- [ ] **Step 3: 验证 HTTP 状态码**

`/api/health/ready` 在所有必要组件 UP 时返回 200；MySQL 或 Redis 任一连接失败时返回 503。运行：

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health/summary
Invoke-WebRequest http://127.0.0.1:8080/api/health/ready
```

---

## Task 6: 重构 Python benchmark 为双层结果、预热排除和可复现实验

**Files:**

- Create: `python-loadtest/bench_config.json`
- Create: `python-loadtest/metrics.py`
- Create: `python-loadtest/runner.py`
- Modify: `python-loadtest/bench.py`
- Modify: `python-loadtest/analyze.py`
- Modify: `python-loadtest/requirements.txt`
- Create: `python-loadtest/tests/test_metrics.py`
- Create: `python-loadtest/tests/test_result_writer.py`

**Interfaces:**

- Consumes: Task 3 的 `backend` 请求参数和 Task 7 的实验配置；
- Produces: `bench_raw.csv`, `bench_summary.csv`, `bench_manifest.json`；
- Produces: `runner.py --config <path> --run-id <id>`，退出码 0 表示全部正式样本成功完成，非 0 表示实验失败。

- [ ] **Step 1: 固定配置文件**

`bench_config.json` 内容为：

```json
{
  "operations": ["create", "verify"],
  "backends": ["mysql", "redis"],
  "concurrency": [1, 10, 50, 100, 200, 500],
  "requestsPerLevel": 10000,
  "repetitions": 3,
  "warmupTokens": 5000,
  "excludeWarmup": true,
  "baseUrl": "http://127.0.0.1:8080"
}
```

- [ ] **Step 2: 抽离百分位和结果写入函数**

`metrics.py` 必须提供以下可测试函数：

```python
def percentile(values: list[float], q: float) -> float: ...
def build_raw_row(context: dict, latencies: list[float], errors: int) -> dict: ...
def summarize_measure_rows(rows: list[dict]) -> dict: ...
```

空延迟列表必须返回失败状态，不得用 0 伪造成功结果；汇总函数只接收 `phase=formal` 行。

- [ ] **Step 3: 明确预热流程**

每个 backend/operation 开始前先准备 1,000 个 Token；预热请求写入 `bench_raw.csv` 时 `phase=warmup`，正式请求写入 `phase=formal`。`bench_summary.csv` 只统计正式行，并在 manifest 中写 `excludeWarmup=true` 和 `warmupTokens=1000`。

- [ ] **Step 4: 统一 backend 请求**

Python 每个 HTTP 请求都通过 query/body 传递 `backend=mysql|redis`，不修改 `application.yml`，不重启 Java。`/token/info?backend=...` 只用于确认后端路由可用；请求失败、状态码非 2xx、JSON 解析失败均计入 errors。

- [ ] **Step 5: 写入 raw 与 summary**

每一个正式重复写一行 raw；同一 `run_id/backend/operation/concurrency` 的配置重复行汇总一行 summary，QPS/P50/P95/P99 使用中位数，error rate 使用最大值，`formal_sample_count` 等于实际参与汇总的 formal 行数。文件使用 UTF-8-SIG，写入采用临时文件 + replace，避免前端读取到半行。

- [ ] **Step 6: 更新分析脚本**

`analyze.py` 默认读取 `bench_summary.csv`，输出：

```text
chart_qps.png
chart_latency.png
chart_error_rate.png
```

图表使用中位数，不再把单次 raw 结果误当最终结论；图中标注并发档位、后端、操作和重复次数。

- [ ] **Step 7: 编写离线测试**

`python -m unittest discover -s python-loadtest/tests -v` 必须覆盖百分位、空列表失败、预热行过滤、重复批次中位数、原子写入字段完整性。测试不启动 Java，不需要 Redis/MySQL。

---

## Task 7: 增加本机实验执行器和前端可配置启动 API

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/experiment/ExperimentController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/experiment/ExperimentRunnerService.java`
- Create: `java-server/src/main/java/com/example/tokenbench/experiment/ExperimentState.java`
- Create: `java-server/src/main/java/com/example/tokenbench/experiment/ExperimentRequest.java`
- Create: `java-server/src/main/java/com/example/tokenbench/experiment/ExperimentResponse.java`
- Create: `java-server/src/test/java/com/example/tokenbench/experiment/ExperimentRunnerServiceTest.java`
- Modify: `java-server/src/main/resources/application.yml`

**Interfaces:**

- Consumes: Task 6 的 `runner.py` 和 Task 1 的 Python 命令/路径配置；
- Produces: `POST/GET /api/experiments` 全套实验生命周期接口；
- Produces: 单实验锁，保证本机同一时间只有一个 runner。

- [ ] **Step 1: 校验请求配置**

后端只接受以下约束：backend 只能是 mysql/redis；并发必须是 `[1,10,50,100,200,500]` 的子集；`requestsPerLevel` 为 1000 到 20000；`repetitions` 固定为 3；`warmupTokens` 为 1000 到 10000；operations 只能是 create/verify。非法配置返回 HTTP 400 和字段级错误。

- [ ] **Step 2: 安全启动 Python 进程**

使用 `ProcessBuilder(List<String> args)` 传入参数列表，不拼接 shell 字符串；为每个 run 创建 `python-loadtest/runs/{runId}/`，写入 `config.json` 和 `runner.log`；Java 只启动本地已配置 Python，不下载或安装软件。

- [ ] **Step 3: 实现状态机**

状态只允许以下迁移：

```text
QUEUED -> RUNNING -> SUCCEEDED
QUEUED -> CANCELLED
RUNNING -> FAILED
RUNNING -> CANCELLED
```

状态保存在 `ConcurrentHashMap<String, ExperimentState>`，同时写入 `bench_manifest.json`；服务重启后通过 manifest 将未完成 run 标为 `FAILED`，不假装继续运行。

- [ ] **Step 4: 实现查询和取消**

`GET /api/experiments/{runId}` 返回当前阶段、百分比、当前 backend/operation、日志文件、raw/summary 文件路径和错误信息。取消只调用 `Process.destroy()`，随后等待最多 5 秒；超时使用 `destroyForcibly()`，并将 manifest 标记为 cancelled。

- [ ] **Step 5: 写 runner 集成测试**

使用假的 Python 命令或测试脚本验证：重复启动返回 HTTP 409、非法配置返回 HTTP 400、正常进程最终 succeeded、非零退出码最终 failed、取消后状态为 cancelled。测试不直接跑 20,000 请求。

---

## Task 8: 完成前端 Experiment Lab 和实验进度

**Files:**

- Create: `frontend/src/api/client.js`
- Create: `frontend/src/api/experiments.js`
- Create: `frontend/src/components/ExperimentProgress.vue`
- Create: `frontend/src/pages/ExperimentLabPage.vue`
- Modify: `frontend/src/App.vue`
- Modify: `frontend/src/data/previewData.js`
- Modify: `frontend/src/style.css`
- Modify: `UPGRADE_CHANGELOG.md`

**Interfaces:**

- Consumes: Task 7 的实验接口；
- Produces: 可填写 backend、operation、并发档、每档请求数、重复次数、预热 Token 的配置界面；
- Produces: `queued/running/succeeded/failed/cancelled` 进度显示和最终 summary 入口。

- [ ] **Step 1: 创建统一 API client**

`client.js` 提供：

```javascript
export async function apiFetch(path, options = {})
export async function apiJson(path, options = {})
```

默认 10 秒超时；HTTP 非 2xx 抛出包含 `status`, `path`, `message` 的错误对象；不在组件中直接拼接 fetch 逻辑。

- [ ] **Step 2: 实现配置表单**

默认值来自实验设计：并发 `[1,10,50,100,200,500]`、请求数 2,000、重复 2、预热 1,000。前端提交前执行同样的字段校验，并显示“预热不计入正式统计”。

- [ ] **Step 3: 实现实验启动和轮询**

点击“开始实验”调用 `POST /api/experiments`；拿到 runId 后每 1 秒调用状态接口；成功后自动读取 summary；失败显示后端 error；页面切换回来后继续读取同一 runId，不重新发起实验。

- [ ] **Step 4: 处理按钮和状态**

运行期间禁用开始按钮，展示当前 backend/operation、完成数量、百分比、已用时间和日志路径；只在 `RUNNING` 状态显示取消按钮。按钮文字必须说明实际动作，例如“开始实验”“取消当前实验”，不能写“提交”。

- [ ] **Step 5: 验证前端构建**

```powershell
cd frontend
npm run build
```

预期：构建成功；在未启动 Java 时页面显示明确的连接错误，不把空白页面误认为无数据。

---

## Task 9: 完成数据库 Explorer、API Console 和健康诊断页

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/explorer/ExplorerController.java`
- Create: `java-server/src/main/java/com/example/tokenbench/explorer/ExplorerService.java`
- Create: `frontend/src/pages/DatabaseExplorerPage.vue`
- Create: `frontend/src/pages/ApiConsolePage.vue`
- Create: `frontend/src/pages/HealthPage.vue`
- Modify: `frontend/src/App.vue`
- Modify: `frontend/src/components/PlaceholderPage.vue`
- Modify: `frontend/src/style.css`

**Interfaces:**

- Consumes: Task 4 的业务 API、Task 5 的健康 API、Task 8 的 `apiJson`；
- Produces: 只读 Redis Key/TTL/类型、MySQL 表/列、现场 API 请求、健康逐项诊断。

- [ ] **Step 1: 实现 Explorer 后端只读接口**

固定接口：

```text
GET /api/explorer/redis/keys?prefix=ntb:v2:&limit=50
GET /api/explorer/redis/key?key=ntb:v2:session:...
GET /api/explorer/mysql/tables
GET /api/explorer/mysql/table/tb_login_session?limit=20
```

服务端拒绝非 `ntb:v2:` 的 Redis key，拒绝不在允许表白名单中的 MySQL 表；不提供任意 Redis 命令和任意 SQL 输入框。

- [ ] **Step 2: 实现 Database Explorer 页面**

左侧显示 Redis Key 列表，中间显示选中 Key 的类型/value/TTL，右侧显示 `tb_` 表列表和字段数；TTL 颜色使用 Redis 红色，MySQL 结构使用蓝色，保留白色工作区。

- [ ] **Step 3: 实现 API Console 页面**

提供创建会话、校验 Token、发送验证码、限流检查四个真实业务操作；显示请求 JSON、响应 JSON、HTTP 状态、耗时和 backend。请求失败时同时显示可定位的 `requestId`。

- [ ] **Step 4: 实现 Health 页面**

显示 Java、MySQL、Redis、schema、runner、结果文件 6 类组件；“刷新诊断”调用 `/api/health/details`，每个异常项必须显示 detail 和下一步排查位置。

- [ ] **Step 5: 手工联调检查**

在浏览器完成：导航切换、API Console 创建会话、Explorer 查询生成的 session key、Health 刷新、Lab 启动一次小规模实验。每项截图路径和现象追加到 `UPGRADE_CHANGELOG.md`。

---

## Task 10: 结果服务、历史批次和报告图表

**Files:**

- Create: `java-server/src/main/java/com/example/tokenbench/benchmark/BenchResultService.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/controller/BenchResultController.java`
- Create: `frontend/src/pages/ResultsPage.vue` 或将结果区域合并到 `OverviewPage.vue`
- Modify: `frontend/src/components/OverviewPage.vue`
- Modify: `python-loadtest/analyze.py`
- Create: `docs/RESULT_DATA_DICTIONARY.md`

**Interfaces:**

- Consumes: Task 6 的 raw/summary/manifest 文件和 Task 7 的 run 状态；
- Produces: 最近实验列表、批次 summary、原始明细和报告用 PNG；
- Produces: 前端 Overview 使用正式 summary 数据后仍保留 `PREVIEW DATA`/`LIVE RESULT` 明确标识。

- [ ] **Step 1: 替换旧 CSV 解析逻辑**

`BenchResultService` 只读取 `bench_raw.csv` 和 `bench_summary.csv`，按 `run_id` 过滤，返回字段类型稳定的 JSON；不再把旧 `bench_result.csv` 当成主文件，也不使用字符串 `split(",")` 解析含扩展字段的 CSV。

- [ ] **Step 2: 增加历史批次接口**

固定接口：

```text
GET /api/bench/runs?limit=20
GET /api/bench/runs/{runId}/summary
GET /api/bench/runs/{runId}/raw?limit=200
```

列表按结束时间倒序，包含 `runId`, `status`, `backends`, `operations`, `concurrency`, `startedAt`, `finishedAt`, `formalSampleCount`。

- [ ] **Step 3: 更新 Overview**

默认显示最近一次成功 run；没有 live run 时显示已明确标注的 preview 数据；正在运行时显示进度信号和最近可用结果，不用 0 覆盖旧结果。

- [ ] **Step 4: 更新报告图表**

`analyze.py` 从 summary 生成 QPS、P95/P99、error rate 三张图，所有图标题写明 backend、operation、并发档和重复次数；输出目录固定为 `python-loadtest/runs/{runId}/charts/`。

- [ ] **Step 5: 写结果字段字典**

`docs/RESULT_DATA_DICTIONARY.md` 逐字段说明单位、统计口径、是否包含预热、缺失值处理和前端展示位置，避免另一位开发者只看 CSV 猜含义。

---

## Task 11: 完成测试、真实小压和正式压测验收

**Files:**

- Create: `java-server/src/test/java/com/example/tokenbench/integration/ApiSmokeTest.java`
- Create: `python-loadtest/tests/test_config_validation.py`
- Create: `docs/SMOKE_TEST_REPORT.md`
- Create: `docs/DEMO_RUNBOOK.md`
- Modify: `README.md`
- Modify: `UPGRADE_CHANGELOG.md`

**Interfaces:**

- Consumes: 所有前置 Task 的 API、schema、runner 和前端；
- Produces: 可重复的本机验收命令、正式结果文件、演示操作手册和问题定位记录。

- [ ] **Step 1: 运行静态构建检查**

```powershell
cd frontend
npm run build

cd ..\java-server
mvn test
mvn clean package -DskipTests

cd ..\python-loadtest
python -m unittest discover -s tests -v
```

三部分全部成功后才允许进入 live smoke test。

- [ ] **Step 2: 运行接口 smoke test**

Java/Redis/MySQL 都启动后执行：

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health/ready
$create = @{ backend = 'redis'; userId = 10001; device = 'smoke-test' } | ConvertTo-Json
$session = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/auth/session/create -ContentType 'application/json' -Body $create
$verify = @{ backend = 'redis'; token = $session.token } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/auth/session/verify -ContentType 'application/json' -Body $verify
```

同一组请求将 `backend` 改为 `mysql` 重复一次；两次都必须 valid=true。

- [ ] **Step 3: 运行小规模真实实验**

先使用 `[1,10]`, 每档 1000 请求、1 次重复验证完整闭环；确认 raw、summary、manifest、runner 状态、前端进度都正常后，删除这批 smoke 结果或标记 `run_type=smoke`，不纳入正式展示。

- [ ] **Step 4: 运行正式实验**

使用当前安全配置 `[1,10,50,100,200,500]`, 每档 2,000 请求、2 次重复、每个后端预热 1,000 Token。MySQL 与 Redis 在同一服务进程中按 backend 请求交替执行，记录同机资源和异常情况。正式结果目录只保留 manifest 指向的文件，不手工修改 CSV。

- [ ] **Step 5: 生成报告图和结论材料**

运行 `python analyze.py --run-id <runId>`，检查三张图是否来自 `bench_summary.csv`；在 `docs/SMOKE_TEST_REPORT.md` 记录机器配置、Java/Redis/MySQL 版本、每次实验时间、错误数和是否有其他程序抢占资源。

- [ ] **Step 6: 完成演示手册**

`docs/DEMO_RUNBOOK.md` 固定现场顺序：启动 Redis/MySQL → 启动 Java → 打开 Health → 注入种子 → API Console 创建/校验 → Explorer 查看 Key/TTL → Lab 配置并启动 → Overview 看 summary → 展示 raw/summary/manifest 和报告图。演示手册必须包含服务异常时的排查命令。

---

## 任务依赖与最终验收门槛

```text
Task 1 配置/实验设计
    ├── Task 2 MySQL schema/seed
    ├── Task 3 双后端路由
    │      └── Task 4 业务模块
    │              └── Task 5 健康诊断
    └── Task 6 Python benchmark
             └── Task 7 实验执行器
                      ├── Task 8 Experiment Lab
                      └── Task 10 结果服务/Overview live data
Task 4 + Task 5 + Task 7 ── Task 9 Explorer/API Console/Health
全部完成 ── Task 11 测试、真实压测、演示报告
```

最终验收必须同时满足：

- `nosql_token_bench` 能幂等创建，7 张 `tb_` 表和种子数据可查询；
- Java 同时连接 MySQL 和 Redis，业务请求只通过 `backend` 参数选择，不需要重启服务；
- HMAC 校验在两个 backend 前保持一致，verify pipeline 没有分叉；
- 前端可以从 Lab 配置并启动一次真实实验，看到进度和最终 summary；
- `bench_raw.csv` 包含 warmup/measure 两类记录，`bench_summary.csv` 不包含 warmup；
- Overview 显示正式 summary 时标记 `LIVE RESULT`，没有结果时才显示 `PREVIEW DATA`；
- Health 页面可以区分 Java、MySQL、Redis、schema、runner、结果文件的状态和原因；
- Explorer 只能读取 `ntb:v2:` 和允许的 `tb_` 表，不开放任意命令；
- `npm run build`、`mvn test`、`python -m unittest discover -s tests -v` 全部通过；
- `UPGRADE_CHANGELOG.md` 能逐项对应所有已执行变更、验证命令、结果和回滚方式；
- `docs/EXPERIMENT_DESIGN.md`、`docs/RESULT_DATA_DICTIONARY.md`、`docs/SMOKE_TEST_REPORT.md`、`docs/DEMO_RUNBOOK.md` 四份文档齐全。

## 当前不执行的内容

- 不现在改 Java 后端；
- 不现在创建或清空 MySQL 数据库；
- 不现在启动真实压测；
- 不现在接入 Redis/MySQL API；
- 不现在删除旧 `token_bench`、`login_token` 或 `bench_result.csv`；
- 不现在制作 PPT，汇报材料后续根据真实结果和演示截图单独准备。
