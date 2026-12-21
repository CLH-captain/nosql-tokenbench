# TokenBench v2.1 联调与冒烟报告

## 1. 目的

本报告用于证明项目在本机可以启动，并且 MySQL、Redis、Java、Python runner 和 Vue 前端能够组成一条可操作链路。它不替代正式性能报告，重点是定位“服务没启动、配置错误、路由错误、结果没落库”等问题。

## 2. 本机环境

| 组件 | 状态 |
|---|---|
| Redis | `D:\Redis`，监听 `6379`，版本 `8.10.1` |
| MySQL | `3306` 可用，版本 `8.0.43` |
| Java | Spring Boot，监听 `8081` |
| Frontend | Vite，监听 `5175` |
| Maven | `D:\apache-maven` |
| Python | `3.11.7` |
| 数据库 | `nosql_token_bench` |
| 无关端口 | `8080` 由其他项目占用，本项目没有停止它 |

## 3. 健康检查

以下接口在 Java 服务启动后使用：

```powershell
Invoke-RestMethod http://127.0.0.1:8081/api/health/summary
Invoke-RestMethod http://127.0.0.1:8081/api/health/details
Invoke-RestMethod http://127.0.0.1:8081/api/health/ready
```

通过标准：

- `Java`、`MySQL`、`Redis` 为 `UP`；
- 7 张正式 `tb_` 表检查通过；
- `resultDirectory` 和 Python runner 检查通过；
- `ready` 不返回可启动但不可用的假健康状态。

本轮真实检查全部通过。Explorer 还额外使用 `COUNT(*)` 精确读取表行数，避免 InnoDB 小表的估算行数显示为 0。

## 4. 业务接口 smoke test

### 4.1 MySQL 和 Redis 会话链路

对两个 backend 分别执行：

```powershell
$created = Invoke-RestMethod -Method Post `
  'http://127.0.0.1:8081/token/create?backend=redis&userId=10001&device=web'

Invoke-RestMethod -Method Post `
  'http://127.0.0.1:8081/token/verify?backend=redis' `
  -ContentType 'application/json' `
  -Body (@{ token = $created.token } | ConvertTo-Json)

Invoke-RestMethod -Method Post `
  'http://127.0.0.1:8081/token/revoke?backend=redis' `
  -ContentType 'application/json' `
  -Body (@{ token = $created.token } | ConvertTo-Json)
```

把上面三个请求中的 `backend=redis` 改为 `backend=mysql` 后重复一次。通过标准：

| backend | 创建 | 创建后验证 | 撤销后验证 |
|---|---|---|---|
| MySQL | 成功 | `valid=true` | `valid=false` |
| Redis | 成功 | `valid=true` | `valid=false` |

安全链路固定为 HMAC 验签、SHA-256 token hash、后端查询、撤销/过期判断。伪造签名在访问存储前短路，不会制造无意义的数据库或 Redis 查询。

### 4.2 其他业务模块

- Redis 验证码完成发送、TTL 保存、成功消费；
- MySQL 验证码写入 `tb_verification_code` 并记录使用时间；
- Redis 和 MySQL 限流接口均能返回允许/阻断结果；
- 审计接口写入 `tb_login_audit`；
- `/api/explorer/overview` 能读取正式表和 `ntb:v2:*` Key 的结构，敏感值不返回。

## 5. runner smoke test 与最终正式批次

### 5.1 早期小规模验收

已用 `[1,2]` 并发、每档 3 至 5 个正式请求和少量预热 Token 验证：

- Java 能创建并管理 runner 子进程；
- 状态 JSON 能从 running 转为 succeeded；
- raw 保留 warmup 和 formal；
- summary 只聚合 formal；
- MySQL 结果索引与 CSV 行数一致；
- 前端实验控制台可以轮询状态并显示结果。

### 5.2 路由问题发现与修复

早期正式尝试中发现 runner 把 `backend` 放在 JSON body，而 Controller 从 query parameter 读取。表面上 runner 的两个 backend 标签都存在，但 MySQL 会话行数没有随 MySQL 批次增长，说明比较不可信。该批次已作废，没有写入正式报告。

修复内容：

- create 的 backend、userId、device 改为 query parameter；
- verify 的 backend 改为 query parameter；
- 请求体只承载业务 body；
- runner 改为每个线程复用 HTTP 连接，减少反复建立连接的客户端噪声；
- 清理项目生成的旧结果和会话数据后重新执行。

### 5.3 最终验证

最终批次 `run_20261221_163515_3d5b15`：

- 状态 `succeeded`，退出码 `0`；
- `bench_raw.csv`：`50` 行，`48` formal + `2` warmup；
- `bench_summary.csv`：`24` 行；
- MySQL 当前批次 `tb_benchmark_result`：`50` 条；
- MySQL `tb_login_session`：`25,000` 条；
- Redis `ntb:v2:*`：`25,020` 个 Key；
- 所有正式批次错误率 `0`，超时数 `0`。

这些结果证明修复后的 runner 确实分别命中了 MySQL 和 Redis，而不是把 backend 标签写在报告里但实际只访问默认后端。

## 6. 已知限制

- 本项目与 Redis、MySQL 和压测客户端运行在同一台机器，结果会受到 CPU、JVM、磁盘、连接池和系统调度影响；
- 8080 被其他项目占用，所以本项目使用 8081，前端代理也固定到 8081；
- 本报告没有把 Redis RDB 快照关闭作为永久配置，压测结束后已恢复原设置；
- smoke test 只证明功能和链路可用，性能结论以 [正式压测报告](FORMAL_BENCHMARK_REPORT.md) 为准。
