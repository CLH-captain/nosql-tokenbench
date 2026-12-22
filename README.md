# TokenBench v2.2：登录会话存储性能实验台

这是高级数据库课程期末大作业工程。项目用同一套 Java 业务链路，对比 MySQL 与 Redis 在登录会话 Token 场景下的存储、查询和安全校验能力。

> English: TokenBench is a Spring Boot and Vue benchmarking platform for comparing Redis and MySQL in token-based authentication, with session management, token verification, rate limiting, real load tests, metrics, and health diagnostics.

## 当前实现边界

当前 v2.2 已完成可联调的业务与实验基础，并在完整认证链路中加入条件滑动续期：

- MySQL 正式数据库：`nosql_token_bench`；正式表统一使用 `tb_` 前缀；
- Java 同时注册 MySQL 与 Redis 存储，通过请求参数 `backend=mysql|redis` 选择，不需要重启服务；
- Token 验证顺序固定为：HMAC 验签 → SHA-256 hash → 选定后端查询 → 撤销/过期判断；
- Redis 会话 Key 使用 `ntb:v2:session:{tokenHash}`，TTL 默认 7200 秒；
- 有效且临近空闲 TTL 的会话按策略滑动续期：默认实验为 20% 普通验证、80% 续期验证；续期受 24 小时绝对生命周期限制，失败不会把有效认证改判为失败；
- Redis 使用 `SET ... XX` 更新已有会话并刷新 TTL，MySQL 使用带撤销/过期条件的更新并复用 `tb_login_session.last_seen_at`；
- 压测结果契约切换为 `bench_raw.csv`、`bench_summary.csv`、`bench_manifest.json`，旧 `bench_result.csv` 仅保留为 legacy；
- Java 已补齐会话、验证码、限流、审计、健康诊断、Explorer 和实验生命周期 API；
- `python-loadtest/runner.py` 已支持统一登录认证阶段压测：`verify`、`rate_limit`、`code_verify`，并支持预热排除、并发执行、P95/P99/错误率/超时数、raw/summary/manifest 三层产物；
- 前端已接入实验控制台、数据库 Explorer、API Console 和健康诊断；Overview 在服务可用且有正式结果文件时显示 `LIVE DATA`，没有正式结果时显示明确的 READY 空状态，不再使用旧批次或随机数据充当当前基线。

完整设计和后续实施边界见：[v2.1 全量实施计划](docs/superpowers/plans/2026-12-21-tokenbench-v2-1-upgrade.md)、[滑动续期实施计划](docs/superpowers/plans/2026-12-22-sliding-session-renewal-plan.md) 和 [实验设计](docs/EXPERIMENT_DESIGN.md)。正式结果请看：[正式压测报告](docs/FORMAL_BENCHMARK_REPORT.md)、[20%续期实测报告](docs/TEST_REPORT_SLIDING_RENEWAL.md)、[80%续期专项报告](docs/TEST_REPORT_SLIDING_RENEWAL_80.md)、[结果数据字典](docs/RESULT_DATA_DICTIONARY.md)、[联调与冒烟报告](docs/SMOKE_TEST_REPORT.md) 和 [本机演示手册](docs/DEMO_RUNBOOK.md)。所有实际修改见：[升级日志](UPGRADE_CHANGELOG.md)。

## 目录结构

```
高级数据库期末大作业/
├── database/mysql/                    MySQL 正式 schema 和可重复种子
├── java-server/                       Spring Boot 服务
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/tokenbench/
│       │   ├── controller/            Token 与压测结果接口
│       │   ├── service/               Token 安全校验链路
│       │   └── store/                 MySQL/Redis 存储抽象与路由
│       └── resources/application.yml  本机服务配置
├── python-loadtest/                   v2.2 runner、结果文件与旧脚本兼容目录
├── tools/seed_data.py                 通过 HTTP 注入会话样本
├── frontend/                          Vue3 + Vite 工作台
└── docs/                              设计计划和实验说明
```

## 环境准备

| 组件 | 版本要求 | 说明 |
|---|---|---|
| JDK | 21 | Spring Boot 编译与运行 |
| Maven | 3.8+ | 当前安装在 `D:\apache-maven`，未修改系统 PATH |
| MySQL | 8.0 | 执行 `database/mysql/001_schema.sql` 和 `002_seed.sql` |
| Redis | 7.x | 默认本机 `localhost:6379` |
| Python | 3.10+ | `tools/seed_data.py` 和后续实验执行器 |
| Node.js | 18+ | 前端 Vite 开发服务器 |

默认读取环境变量 `MYSQL_PASSWORD`、`REDIS_PASSWORD`；未设置时按空密码连接，适配本机开发环境。正式演示前请按本机账号修改环境变量或配置文件。

## 启动步骤

### 1. 初始化 MySQL

在项目根目录执行，`SOURCE` 路径才会正确解析：

```bash
mysql -uroot -p < java-server/src/main/resources/schema.sql
```

也可以分别执行：

```bash
mysql -uroot -p < database/mysql/001_schema.sql
mysql -uroot -p < database/mysql/002_seed.sql
```

`002_seed.sql` 注入 20 个可重复使用的演示用户，`tools/seed_data.py` 会用这批用户生成更多会话样本；扩大的是会话数据量，不要求制造大量业务用户。

### 2. 启动 Redis 和 Java

先复制本机配置模板，再把 `spring.datasource.password` 替换为本机 MySQL root 密码：

```powershell
Copy-Item java-server/config/application-local.example.yml java-server/config/application-local.yml
```

`application-local.yml` 只保存在本机并已加入 `.gitignore`，不要将真实密码提交到团队仓库。

Redis 使用本机目录 `D:\Redis` 中的 `redis-server.exe`。可以双击该目录下的 `start.bat`，或者在 PowerShell 执行：

```powershell
cd D:\Redis
.\redis-server.exe .\redis.conf
```

```bash
cd java-server
D:\apache-maven\bin\mvn.cmd clean package -DskipTests
java -jar target/token-bench-1.0.0.jar
```

如果本机 8080 已被其他项目占用，可只对本次进程临时改用 8081：

```bash
java -jar target/token-bench-1.0.0.jar --server.port=8081
```

服务启动后，可分别检查两个后端标签：

```bash
curl "http://localhost:8080/token/info?backend=mysql"
curl "http://localhost:8080/token/info?backend=redis"
```

### 3. 注入会话样本

首次运行先安装 Python 依赖：

```bash
pip install -r python-loadtest/requirements.txt
```

```bash
python tools/seed_data.py --base-url http://127.0.0.1:8080 --users 5000
```

脚本只调用 Java HTTP API，不直连数据库；结果写入 `tools/seed_manifest.json`。如果只需要一小批样本，可使用 `--users 100`。

## v2.2 后端接口约定

创建会话：

```bash
curl -X POST "http://localhost:8080/token/create?backend=redis&userId=10001&device=web"
curl -X POST "http://localhost:8080/token/create?backend=mysql&userId=10001&device=web"
```

验证会话：

```bash
curl -X POST "http://localhost:8080/token/verify?backend=redis" \
  -H "Content-Type: application/json" \
  -d '{"token":"<创建接口返回的 token>"}'
```

验证响应会包含 `valid`、`backend`、`userId`、`sessionId`、`expiresAt`、`verificationMs`、`renewalMs`、`renewed` 和 `renewalStatus`。无效签名在访问存储前直接返回，保证 MySQL 与 Redis 的正式压测都走同一安全链路。

准备临近过期的压测会话：

```bash
curl -X POST "http://localhost:8081/api/benchmark/session/prepare-renewal" \
  -H "Content-Type: application/json" \
  -d '{"backend":"redis","userId":10001,"device":"bench-renewal","count":2,"remainingTtlSeconds":600}'
```

该接口只用于本机压测 setup，不进入 `bench_raw.csv`。正式 `verify` 请求仍然先验签，再查后端；当前默认实验按确定性比例分配约 80% 临近过期会话和 20% 普通会话，续期只在剩余 TTL 不超过 20% 且未达到 24 小时绝对生命周期时发生。

现场业务接口统一位于 `/api/auth`：

- `POST /api/auth/session/create|verify|revoke`：JSON 中传 `backend`、`userId`、`device` 或 `token`；
- `POST /api/auth/verification/send|verify`：演示验证码的生成、TTL 和消费；
- `POST /api/auth/rate-limit/check`：固定窗口限流，可选 `backend`、`subjectKey`、`route`、`limit`、`windowSeconds`；
- `POST /api/benchmark/rate-limit/check`：正式 runner 使用的限流阶段接口，不写入逐请求审计；
- `POST /api/benchmark/verification/prepare|verify`：正式 runner 使用的固定验证码池准备和校验接口；
- `GET /api/health/summary|details|ready`：区分整体状态和具体故障原因；
- `GET /api/explorer/overview`：只读查看 `tb_` 表和 `ntb:v2:*` Key 的结构/TTL，不返回敏感值。
- `GET /api/activity?date=YYYY-MM-DD`：读取最近项目操作或指定日期的操作日志，不记录页面导航等细粒度事件。

正式实验由 `POST /api/experiments` 启动，前端实验控制台会自动轮询 `GET /api/experiments/{runId}`。同一时间只允许运行一个本机实验；可用 `POST /api/experiments/{runId}/cancel` 取消。

## 压测结果契约

v2.2 约定如下：

- `bench_raw.csv`：每个后端、操作、并发档位和重复批次的原始统计；
- `bench_summary.csv`：排除 warmup 后按正式规则汇总的统计；
- `bench_manifest.json`：运行参数、机器信息、时间、样本范围和结果文件校验信息；
- `runs/`：单次实验日志和异常记录。
- `bench_raw.csv` 额外记录 `renewal_requests`、`renewal_success_requests`、`renewal_failed_requests`、`renewal_rate` 和 `renewal_p99_ms`；`bench_summary.csv` 对这些字段按正式重复计算中位数/最大失败率。

本机演示默认实验参数为：正式阶段 `verify, rate_limit, code_verify`，并发 `[10, 50, 100, 200, 400, 600, 800, 1000, 1500, 2000]`，每档 2,000 个正式请求，2 次重复，每个后端 50,000 个 Token 预热和 5,000 个真实 Token 验证预热；两类预热都保留原始记录但不计入正式统计，正式阶段按重复序号交替执行 MySQL 与 Redis。验证码固定使用本地测试码 `123456`，每次重复重置使用状态和 300 秒 TTL，不把生成验证码计入压测。增加 800、1000、1500 和 2000 并发用于观察高并发拐点；如本机出现明显超时，可在前端取消对应档位。实验执行器一次只允许运行一批实验。

正式入口是：

```powershell
cd java-server
java -jar target/token-bench-1.0.0.jar --server.port=8081
```

前端配置好参数后直接点击“启动真实实验”，不需要手动切换 MySQL/Redis 或编辑配置重启。当前默认值已经按本机可稳定演示的规模设置为每档 `2,000` 个正式请求、`2` 次重复、`50,000` 个 Token 池和 `5,000` 次真实验证预热；如果机器负载偏高，可在前端继续降低请求数、预热数量或并发档位。

现有 `python-loadtest/bench.py` 和 `bench_result.csv` 是旧版本兼容资产，不作为 v2.2 正式入口。

## 前端

```bash
cd frontend
npm install
npm run dev -- --port 5175
```

浏览器打开 <http://127.0.0.1:5175/>。当前开发代理默认指向 Java `8081`；如果 Java 使用 8080，可设置 `VITE_BACKEND_URL=http://localhost:8080` 后再启动。页面包含 Hermes-inspired 工程工作台壳层、总览、实验控制台、数据库 Explorer、API Console、健康诊断、右侧项目操作日志抽屉和 MySQL/Redis 多维对比图表。

生产构建：

```bash
npm run build
```

## 实验解释主线

- Redis 适合 Token/会话、限流计数和验证码这类高频、简单 Key 查询，优势主要来自内存数据结构、TTL 和较低协议/查询开销；
- MySQL 保留关系约束、持久化、审计和复杂查询能力，代价是 SQL 执行、连接池和事务日志开销；
- 总览和实验控制台不只比较 QPS，还会同时呈现 P99 趋势、Redis/MySQL QPS 倍率、Token 验证/登录限流/验证码校验三个阶段的柱状对比、P50/P95/P99、错误率、超时数和后端健康状态；
- 当前正式批次中 Redis 在登录限流和验证码校验六档并发全部领先，在完整 `verify` 链路五档领先、400 并发略低；这个小幅反转会保留在图表和报告中，用于说明完整 Java/HTTP 链路与存储微基准的区别；
- Redis 更容易在独立服务、纯内存 KV、简单读写、TTL/计数器/限流、批量或流水线场景中体现优势；MySQL 的索引和 Buffer Pool 可能让同机点查场景非常接近；
- 结论必须以同一机器、同一 Java 链路、同一请求口径和原始 CSV 为依据，不把预览数据当成实验结果。
