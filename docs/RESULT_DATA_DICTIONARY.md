# TokenBench v2.2 结果数据字典

本文定义实验执行器生成的三个正式结果文件，以及 Java 写入 MySQL 结果索引时采用的字段口径。

## 1. 结果文件关系

```text
Java 实验配置
      ↓
Python runner
      ├── bench_raw.csv       每个批次、阶段的原始统计
      ├── bench_summary.csv   只汇总 formal 阶段
      ├── bench_manifest.json 运行上下文和文件审计
      └── runs/{runId}.*      配置、状态、日志
      ↓
MySQL tb_benchmark_run / tb_benchmark_result
      ↓
Overview、Explorer、正式报告
```

正式实验的唯一主键上下文是 `run_id`，同一 `run_id` 下每条 raw 记录通过 `backend`、`operation`、`concurrency`、`repeat_index` 和 `phase` 定位。

## 2. `bench_raw.csv`

每一行代表一次“后端 × 操作 × 并发档位 × 重复批次 × 阶段”的统计，不是单个 HTTP 请求日志。

| 字段 | 类型 | 含义 |
|---|---|---|
| `run_id` | string | Java 创建的实验批次标识 |
| `started_at` | datetime | 该统计批次开始时间，带时区 |
| `backend` | enum | `mysql` 或 `redis` |
| `operation` | enum | formal 使用 `verify`、`rate_limit` 或 `code_verify`；warmup 使用真实的 `create` |
| `concurrency` | int | 该批次使用的并发 worker 数 |
| `repeat_index` | int | 正式重复序号；预热行使用 `0` |
| `phase` | enum | `warmup` 或 `formal` |
| `total_requests` | int | 该批次计划请求数 |
| `success_requests` | int | HTTP 业务成功请求数 |
| `duration_ms` | decimal | 批次整体耗时 |
| `qps` | decimal | `success_requests / duration_seconds` |
| `avg_ms` | decimal | 已完成请求耗时的平均值 |
| `min_ms` | decimal | 已完成请求最小耗时 |
| `p50_ms` | decimal | 已完成请求 P50 耗时 |
| `p95_ms` | decimal | 已完成请求 P95 耗时 |
| `p99_ms` | decimal | 已完成请求 P99 耗时 |
| `max_ms` | decimal | 已完成请求最大耗时 |
| `errors` | int | 失败、HTTP 错误或响应解析错误数 |
| `error_rate` | decimal | `errors / total_requests` |
| `timeout_count` | int | 客户端超时或连接超时数 |
| `token_pool_size` | int | 当前可用于 `verify` 的 Token 池规模；其他阶段记录当时的池规模 |
| `client_host` | string | 压测客户端机器名 |
| `renewal_requests` | int | 本批次进入临近过期续期池的请求数；仅 `verify` formal 有意义 |
| `renewal_success_requests` | int | 响应 `renewalStatus=RENEWED` 的续期请求数 |
| `renewal_failed_requests` | int | 响应 `renewalStatus=RENEWAL_FAILED` 的续期请求数；不等同于认证失败 |
| `renewal_rate` | decimal | `renewal_requests / total_requests` |
| `renewal_p99_ms` | decimal | 仅续期请求的端到端客户端 P99，单位毫秒 |

### 2.1 阶段规则

- `warmup` 必须保留，便于说明连接建立、JVM 和缓存进入稳定状态的过程；当前 warmup 使用 `create` 操作准备 Token 池；
- `warmup_verify` 必须保留，表示使用真实 `/token/verify` 预热 HMAC、HTTP、连接池和后端查询路径；
- `formal` 才能进入 `bench_summary.csv`；
- 预热请求可以写入 MySQL 和 Redis，因为它们的目的就是准备真实数据；会话创建不属于当前正式阶段；
- 当前正式阶段为 `verify`、`rate_limit` 和 `code_verify`；
- `code_verify` 的固定验证码内容为本机配置中的 `123456`，每次重复只重置使用状态和 TTL，不重新生成内容；
- 限流和验证码的准备接口属于 setup，不计入 formal 请求耗时；
- `prepare-renewal` 生成的临近过期 Token 只用于正式 `verify` 的续期池，setup 调用本身不写 raw 统计；
- `verify` 默认使用确定性累积分配约 `80%` 续期请求和 `20%` 普通请求，目标续期比例为 `80%`；
- `renewal_failed_requests` 不增加 `errors`，因为续期失败不会让仍然有效的认证失败；续期失败必须通过独立字段呈现；
- 预热请求不能进入 QPS、延迟中位数、错误率和正式样本数的汇总；
- 如果 formal 有任何错误，summary 的 `success` 必须为 `false`，不能只看平均 QPS。

## 3. `bench_summary.csv`

summary 按 `run_id + backend + operation + concurrency` 生成一行，使用该组合下的正式重复批次进行汇总。

| 字段 | 类型 | 含义 |
|---|---|---|
| `run_id` | string | 实验批次标识 |
| `backend` | enum | `mysql` 或 `redis` |
| `operation` | enum | `verify`、`rate_limit` 或 `code_verify`；旧 `create` 不进入正式 summary |
| `concurrency` | int | 并发档位 |
| `repetitions` | int | 参与汇总的 formal 重复次数 |
| `qps_median` | decimal | 重复批次 QPS 的中位数 |
| `qps_min` | decimal | 重复批次 QPS 最小值 |
| `qps_max` | decimal | 重复批次 QPS 最大值 |
| `avg_ms_median` | decimal | 重复批次平均延迟的中位数 |
| `p50_ms_median` | decimal | 重复批次 P50 的中位数 |
| `p95_ms_median` | decimal | 重复批次 P95 的中位数 |
| `p99_ms_median` | decimal | 重复批次 P99 的中位数 |
| `error_rate_max` | decimal | 重复批次中最高错误率 |
| `renewal_requests_median` | decimal | 续期请求数的中位数 |
| `renewal_success_requests_median` | decimal | 续期成功数的中位数 |
| `renewal_failed_requests_median` | decimal | 续期失败数的中位数 |
| `renewal_rate_median` | decimal | 续期触发率的中位数 |
| `renewal_success_rate_median` | decimal | 续期成功率的中位数 |
| `renewal_p99_ms_median` | decimal | 续期请求 P99 的中位数，单位毫秒 |
| `renewal_failure_rate_max` | decimal | 重复批次中最高续期失败率 |
| `formal_sample_count` | int | 参与汇总的 formal raw 行数，当前报告为 `2` |
| `success` | boolean | 所有参与汇总的 formal 批次是否无错误 |

前端 Overview 优先读取 summary，报告中的对比图也必须以 summary 为输入。需要解释单次重复细节时再回到 raw。

## 4. `bench_manifest.json`

manifest 是一次实验的审计入口，当前字段如下：

| 字段 | 含义 |
|---|---|
| `runId` | 批次标识 |
| `status` | `succeeded`、`failed` 或其他生命周期状态 |
| `startedAt` / `finishedAt` | 批次开始和结束时间 |
| `machine` | runner 所在机器名 |
| `pythonVersion` | runner 使用的 Python 版本 |
| `baseUrl` | Java API 根地址 |
| `backends` | 本次参与比较的后端列表 |
| `operations` | 本次参与实验的业务操作列表 |
| `concurrency` | 并发档位列表 |
| `requestsPerLevel` | 每个 formal 批次的请求数 |
| `repetitions` | 每个组合的正式重复次数 |
| `warmupTokens` | 每个后端的预热 Token 数 |
| `excludeWarmup` | 是否排除 warmup，正式实验必须为 `true` |
| `verificationFixtureUserId` | 验证码固定测试用户，当前为 `10001` |
| `verificationFixtureCode` | 验证码固定测试码，当前为 `123456` |
| `verificationFixtureTtlSeconds` | 验证码固定测试池 TTL，当前为 `300` 秒 |
| `sessionIdleTtlSeconds` | 会话空闲 TTL，当前为 `7200` 秒 |
| `sessionMaxLifetimeSeconds` | Token 绝对生命周期上限，当前为 `86400` 秒 |
| `renewalThresholdRatio` | 续期阈值比例，当前为 `0.20` |
| `renewalRequestRatio` | 正式续期请求比例，当前为 `0.80` |
| `renewalRemainingTtlSeconds` | 续期 fixture 生成时的剩余 TTL，当前为 `600` 秒 |
| `verifyWarmupRequests` | 每后端真实 Token 验证预热请求数，正式批次为 `5000` |
| `backendOrder` | 后端调度策略，正式批次为 `alternating-per-repeat` |
| `rawPath` / `summaryPath` | 结果文件路径 |
| `rawRows` / `summaryRows` | 文件行数，不含 CSV 表头 |
| `errors` | runner 级错误列表 |

## 5. Java 结果索引

Java 将 raw 统计写入 `nosql_token_bench.tb_benchmark_result`，将运行元数据写入 `tb_benchmark_run`。数据库索引的用途是让 Explorer 和健康诊断能看到批次是否落库，不替代磁盘上的 CSV 结果。

- `tb_benchmark_run`：一批实验一行，保存配置 JSON、状态、结果目录、开始结束时间和错误消息；
- `tb_benchmark_result`：raw 每行一条，保存后端、操作、并发、重复、阶段、QPS、延迟分位数、错误率和 Token 池规模；
- 当前批次要求 `tb_benchmark_result` 精确行数等于 `bench_raw.csv` 数据行数；
- Explorer 的 MySQL 行数使用 `COUNT(*)`，不使用 InnoDB 可能不准确的估算值。

## 6. backend 路由契约

这是结果可信度的关键约束：

```text
POST /token/create?backend=mysql|redis&userId=10001&device=web
body: {}

POST /token/verify?backend=mysql|redis
body: {"token":"..."}

POST /api/benchmark/rate-limit/check
body: {"backend":"mysql|redis", "subjectKey":"...", "route":"session/verify", "limit":1000000, "windowSeconds":60}

POST /api/benchmark/verification/prepare
POST /api/benchmark/verification/verify
body: {"backend":"mysql|redis", "userId":10001, "scene":"...", "code":"123456"}
```

`backend` 必须是 query parameter，因为 Java Controller 从请求参数读取它；不能只放在 JSON body。runner 已按该契约发送，正式批次也用 MySQL 会话行数和 Redis Key 数量进行了交叉验证。

## 7. 结果检查清单

提交或汇报前至少检查：

1. manifest 的状态为 `succeeded` 且 `errors` 为空；
2. raw 同时包含 warmup 和 formal，summary 只包含 formal；
3. formal 的 `error_rate`、`timeout_count` 和 `errors` 都为零，或报告中明确解释非零值；
4. `summaryRows = 后端数 × 3 个正式阶段 × 并发档位数`；当前批次为 `2 × 3 × 6 = 36`；
5. MySQL `tb_benchmark_result` 行数与 raw 数据行数一致；
6. backend 标签和数据库/Redis 实际数据落点一致；
7. 报告明确写出本机、持久化设置、Java 入口和实验规模。
