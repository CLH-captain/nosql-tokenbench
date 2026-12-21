# TokenBench v2.1 实验设计说明

本文是项目的实验口径基线。后续代码、前端字段和汇报材料都应以此文件为准；若参数需要变化，先在 `UPGRADE_CHANGELOG.md` 记录原因，再修改实现。

## 1. 实验问题

在同一台开发机、同一套 Java HTTP 业务链路和同一套 Token 安全校验逻辑下，比较 MySQL 与 Redis 作为会话 Token 存储时的能力边界：

1. 简单写入（创建会话）的吞吐和延迟如何变化；
2. 验签后读取会话（正式主场景）的吞吐和尾延迟如何变化；
3. 并发升高后，哪一种后端更早出现延迟抖动或错误；
4. Redis 的性能优势是否以持久化、可审计性和复杂查询能力为代价。

## 2. 控制变量

| 项目 | 固定口径 |
|---|---|
| 业务入口 | Java Spring Boot HTTP API |
| 验证流程 | HMAC-SHA256 验签 → SHA-256 token hash → 后端查询 → 撤销/过期判断 |
| Token 格式 | 同一份 Java 代码生成，两个后端不改变 Token 内容 |
| MySQL 数据库 | `nosql_token_bench` |
| MySQL 表前缀 | `tb_` |
| Redis Key 前缀 | `ntb:v2:` |
| 会话 TTL | 默认 7200 秒；验证码等业务 TTL 单独定义 |
| 正式并发档位 | `1, 10, 50, 100, 200, 500` |
| 每档正式请求 | 2,000（本机演示默认值） |
| 重复次数 | 每个后端 × 操作 × 并发档位 2 次；正式报告按实际配置记录，不把重复次数写死在代码中 |
| 预热 | 每个后端 1,000 个 Token；只建立连接和数据，不计入正式统计 |
| 执行约束 | 同一时间只允许一个实验批次运行 |
| 数据源 | 本机自拟演示用户和会话数据，不使用旧库旧表作为正式样本 |

唯一自变量是 `backend=mysql|redis`。前端允许一次实验配置两个后端，但执行器会用同一个请求模型分别运行，避免人工切换配置造成误差。

## 3. 业务场景

正式业务模块按“高频简单 KV + 可审计关系数据”的组合设计：

- 登录会话：Redis 保存 `session:{tokenHash}` 和用户会话索引；MySQL 保存 `tb_login_session`；
- 验证码：Redis 使用带 TTL 的验证码 Key；MySQL 使用 `tb_verification_code` 保留过期和使用记录；
- 限流：Redis 使用窗口计数或有序集合；MySQL 使用 `tb_rate_limit_event` 形成可追溯统计；
- 登录审计：MySQL `tb_login_audit` 记录请求、后端、动作、结果和扩展 JSON；Redis 只承担高频访问路径，不代替审计归档。

本轮先完成登录会话的双后端基础，验证码、限流、审计和健康诊断按施工计划接入。这样不会把多个业务模块同时混进第一轮性能基线，便于解释结果。

## 4. 结果文件

### 4.1 `bench_raw.csv`

每一行对应一个后端、一个操作、一个并发档位、一次重复、一个阶段。至少包含：

`run_id, backend, operation, concurrency, repeat_index, phase, total_requests, success_requests, duration_ms, qps, avg_ms, min_ms, p50_ms, p95_ms, p99_ms, max_ms, errors, error_rate, timeout_count, token_pool_size`

其中 `phase=warmup` 的行必须保留，供复盘连接预热和缓存状态，但不得进入正式汇总。

### 4.2 `bench_summary.csv`

只包含 `phase=formal` 的汇总行，按 `backend + operation + concurrency` 聚合配置中的正式重复批次，给出中位数/范围及成功标识。前端 Overview 和报告图优先消费该文件。

### 4.3 `bench_manifest.json`

记录本次运行的完整上下文：

- runId、开始/结束时间、Git 或工作区版本标识；
- Python、Java、MySQL、Redis 版本和本机基本配置；
- 并发档位、请求数、重复次数、预热数、超时阈值；
- 两个后端的配置标签、结果文件路径和行数；
- 异常、取消和部分完成状态。

## 5. 指标定义

- QPS：`success_requests / duration_seconds`；
- 平均延迟：所有已完成请求耗时的算术平均；
- P50/P95/P99：已完成请求延迟分位数；
- 错误率：`errors / total_requests`；
- 超时数：超过客户端超时阈值或连接失败的请求数；
- 成功率：`success_requests / total_requests`；
- 加速比：`Redis 指标 / MySQL 指标`，对 QPS 使用比值，对延迟使用 `MySQL / Redis`；
- 稳定性：正式重复批次的中位数、范围和错误率上界；
- 健康上下文：实验开始和结束时 Java、MySQL、Redis 的可用状态及关键连接池信息。

## 6. 解读边界

本实验比较的是“同机、同服务、同请求链路”下的工程表现，不宣称代表所有生产环境。因为 MySQL、Redis、Java 和压测客户端都可能运行在同一台机器上，报告必须写明 CPU、内存、磁盘、Redis 持久化设置、MySQL Buffer Pool 和连接池配置。

如果 Redis 领先，应从内存 KV、命令路径和连接开销解释；如果 MySQL 在某个低并发档位接近或领先，应保留该结果并解释为缓存命中、JVM/网络抖动或本机资源竞争，不能为了符合预期而删数据。

## 7. 前端展示口径

前端分为总览、实验控制台、数据库 Explorer、API Console 和健康诊断五个模块：

- 总览：正式汇总、吞吐趋势、最近实验和当前服务状态；
- 实验控制台：选择后端、操作、并发、重复、预热和统计指标，并启动唯一实验；成功后在当前页面展示该批次的 P99 趋势、QPS 倍率和业务场景对比；
- 数据库 Explorer：展示实际 Redis Key 规范、TTL、数据类型、MySQL 表和索引；
- API Console：现场创建/验证/撤销会话，显示请求参数、响应和耗时；
- 健康诊断：分别检查 Java、MySQL、Redis、结果目录和执行器锁，并给出可定位的错误信息。
- 操作日志消息中心：从右侧抽屉查看最近有意义的业务动作，并按自然日筛选；不记录页面切换等导航噪声。

服务没有最新结果时，总览使用最终缩小规模正式批次的 24 条 summary 作为 `TESTED BASELINE`；服务产生新结果后自动切换为 `LIVE DATA`。不得随机生成 QPS、P99 或曲线形状来替代正式数据。

## 8. Redis 与 MySQL 结果的解释方式

本实验不把“Redis 必须更快”作为统计前提。当前测量链路是：

`HTTP → Spring Boot → HMAC-SHA256/Token 处理 → backend 存储查询 → 返回`

因此结果反映的是同一台机器上的完整业务实现，而不是 Redis 命令与 SQL 语句的孤立微基准。MySQL 的索引、Buffer Pool 和连接池命中可能抵消一部分 SQL 开销；Redis 侧的多命令写入、Java 调度、网络往返和本机持久化竞争也会影响结果。只有在相同业务链路、相同数据和相同统计规则下保留这些结果，才能说明真实能力边界。

Redis 更容易在以下场景中体现优势：独立数据库服务、数据完全驻留内存、简单 `GET/SET/MGET`、大量并发客户端、TTL/计数器/限流等原子 KV 操作，以及使用批量或流水线减少往返。MySQL 更可能接近或领先的场景包括同机运行、单点索引查询、Buffer Pool 命中、共享 Java/HTTP/CPU 资源，以及 Redis 一个业务动作需要连续执行多条命令的情况。
