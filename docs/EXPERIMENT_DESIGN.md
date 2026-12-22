# TokenBench v2.2 登录认证阶段实验设计

本文是当前实现和现场汇报的唯一实验口径。最终方案不再拆分成两个展示模式，也不保留旧版 `create`/`verify` 正式基线。一次实验覆盖登录认证中的三个关键阶段，分别展示 Redis 和 MySQL 在各自业务动作上的差异；其中 `verify` 在完整认证链路中增加条件滑动续期，用来观察 TTL 续期带来的真实读写差异。

## 1. 实验问题

在同一台开发机、同一套 Java HTTP 服务和同一套客户端统计规则下，回答三个问题：

1. 完整 Token 验证链路中，两种后端的吞吐、P99 和稳定性如何变化
2. 登录限流和验证码消费这类 Redis 典型业务中，内存 Key、原子计数和 TTL 能否体现优势
3. 并发升高后，优势来自哪一个业务阶段，MySQL 在什么阶段仍可能接近或略高

实验结论只描述本机当前实现，不把 Redis 的一般性特点夸大为任何环境下都必然更快。

## 2. 统一实验范围

### 2.1 正式阶段

| operation | 业务含义 | 正式请求做什么 | 不包含什么 |
|---|---|---|---|
| `verify` | Token 验证 | HMAC-SHA256 验签、计算 hash、查询存储、检查撤销/过期状态，必要时条件续期 | 不绕过验签直接查 Redis，不把续期 setup 计入正式请求 |
| `rate_limit` | 登录接口固定窗口限流 | 对同一类登录请求执行计数检查，返回 allowed/count/remaining | 不把超过限额的业务拒绝当成客户端错误 |
| `code_verify` | 一次性验证码校验 | 读取验证码、比较 hash、成功后消费验证码 | 不把验证码生成时间计入正式统计 |

会话 `create` 只作为 `verify` 的 Token 预热动作。它可以出现在 `bench_raw.csv` 的 warmup 行中，但不会进入 `bench_summary.csv`，也不会出现在总览的正式阶段图表里。

### 2.2 控制变量

| 项目 | 固定口径 |
|---|---|
| 业务入口 | Java Spring Boot HTTP API |
| 存储后端 | MySQL `nosql_token_bench` 与 Redis `ntb:v2:` |
| Token 安全流程 | HMAC-SHA256 → SHA-256 token hash → 后端查询 → 撤销/过期判断 |
| 会话续期策略 | 空闲 TTL `7200 s`；剩余 TTL `<=20%` 时尝试续期；绝对生命周期 `86400 s` |
| 正式续期比例 | 默认 `20%` 普通验证 + `80%` 临近过期验证；使用确定性累积分配，不随机采样 |
| 续期池 | 每个后端按正式请求数的 `80%` 准备剩余 TTL `600 s` 的 fixture Token |
| 正式操作 | `verify`、`rate_limit`、`code_verify` |
| 并发档位 | `10、50、100、200、400、600、800、1000` |
| 每档请求数 | `2,000` |
| 正式重复 | `2` 次，summary 使用中位数 |
| Token 池预热 | 每个后端 `50,000` 个，准备可重复验证的正式 Token |
| Token 验证预热 | 每个后端 `5,000` 次真实 `verify`，`phase=warmup_verify`，不进入正式汇总 |
| 后端调度 | 同一阶段、并发和重复内按序号交替执行 MySQL/Redis |
| 客户端超时 | `10,000 ms` |
| 验证码用户 | `10001` |
| 验证码内容 | 固定 `123456`，只重置使用状态和 TTL |
| 验证码 TTL | `300 s` |
| 执行约束 | 同一时间只允许一个实验批次 |

正式请求总量为 `192,000`（`2 后端 × 3 阶段 × 8 档并发 × 2 重复 × 2,000`）。其中 `verify` 默认约 80% 请求进入续期池，setup 不计入该数量。唯一自变量是 `backend=mysql|redis`；阶段是同一业务场景中的分层观察维度，不是两套彼此割裂的实验。

## 3. 业务实现口径

### 3.1 Token 验证

两个后端都先执行同一套 HMAC 验签和 hash 计算，再按 `backend` 查询：

```text
POST /token/verify?backend=mysql|redis
body: {"token":"..."}
```

Redis 读取 `ntb:v2:session:{tokenHash}` 并检查 TTL；MySQL 按唯一 Token hash 查询 `tb_login_session`，再检查 `expires_at` 和撤销状态。验证失败的签名在访问存储前直接结束，两个后端的安全链路不分叉。

完整验证链路固定为：

```text
HMAC 验签 → SHA-256 token hash → 后端查询 → revoked/expiry 判断
→ 绝对生命周期判断 → 临近过期时条件续期 → 返回认证结果
```

续期不是重新签发 Token，也不会改变 Token 的身份字段。Redis 使用 `SET ... XX` 只更新仍存在的会话 Key，并同步刷新 TTL 和用户会话索引；MySQL 使用带 `revoked_at IS NULL` 与 `expires_at > CURRENT_TIMESTAMP(3)` 条件的 `UPDATE`，并复用 `tb_login_session.last_seen_at`。如果续期写入失败，响应仍保持 `valid=true`，只将 `renewalStatus` 标记为 `RENEWAL_FAILED`；无效、撤销、过期或达到绝对生命周期上限的 Token 不会续期。

压测 setup 接口为：

```text
POST /api/benchmark/session/prepare-renewal
body: {"backend":"redis","userId":10001,"device":"bench-renewal","count":1000,"remainingTtlSeconds":600}
```

setup 返回的 Token 只进入 runner 的续期池，不写入 raw/summary，不计入 QPS、延迟和错误率。

### 3.2 登录限流

```text
POST /api/benchmark/rate-limit/check
body: {
  "backend":"mysql|redis",
  "subjectKey":"...",
  "route":"session/verify",
  "limit":1000000,
  "windowSeconds":60
}
```

Redis 使用 `INCR`，第一次计数时设置 `EXPIRE`；MySQL 在 `tb_rate_limit_event` 上执行窗口记录 upsert，再查询当前计数。每个正式批次使用独立 subject key，避免不同批次互相污染。

### 3.3 验证码校验

准备接口：

```text
POST /api/benchmark/verification/prepare
```

校验接口：

```text
POST /api/benchmark/verification/verify
body: {"backend":"mysql|redis", "userId":10001, "scene":"...", "code":"123456"}
```

验证码明文只存在本机 runner 配置和请求体中，数据库和 Redis 只保存 SHA-256 hash。每个正式重复开始前，runner 为本次重复创建一组唯一 scene，重置同一固定验证码的使用状态并刷新 TTL。这样既保留“一次性验证码”语义，又不让随机生成验证码成为变量。

## 4. 预热和正式统计

预热分为两层：第一层使用真实 `/token/create` 建立可重复验证的 Token 池，第二层使用真实 `/token/verify` 预热 HMAC、HTTP 连接、连接池、Redis GET/Jackson 反序列化和 MySQL JDBC 查询路径。`verify` 正式组还会在 setup 阶段准备剩余 TTL 为 600 秒的续期 Token 池，但续期池准备不属于正式请求。三类准备动作都写入 MySQL 或 Redis，但有以下硬性规则：

- `phase=warmup` 和 `phase=warmup_verify` 行必须保留在 `bench_raw.csv`，用于审计和解释启动成本
- warmup 不进入 `bench_summary.csv`
- warmup 不参与 QPS、P50/P95/P99、错误率和正式样本数
- Token 续期池、验证码池和限流 Key 的初始化同样属于 setup，不计入正式阶段耗时

为避免固定执行顺序造成 JVM、连接池、CPU 和 GC 状态偏差，runner 先为两个后端分别完成两层预热，再按“同一操作 + 同一并发档位 + 同一重复序号”成对执行正式请求。奇数重复按配置顺序执行，偶数重复反转后端顺序；summary 仍只按后端、操作和并发档位汇总正式行。

正式请求只统计三个 operation。每个后端、阶段、并发档位和重复序号形成一组，runner 记录整体耗时和每个请求延迟，再按重复序号计算中位数。`verify` 组额外记录续期请求数、成功数、失败数、续期比例和续期请求的 P99；续期失败不会增加认证错误数，但会单独进入续期失败率。

## 5. 结果文件和数据库索引

```text
Java Experiment API
        ↓
Python runner
        ├── bench_raw.csv       warmup + warmup_verify + formal 原始批次
        ├── bench_summary.csv   只汇总 formal
        ├── bench_manifest.json 运行上下文和审计信息
        └── runs/{runId}.*      状态、日志和异常
        ↓
MySQL tb_benchmark_run / tb_benchmark_result
        ↓
Vue 总览、实验控制台和正式报告
```

`bench_raw.csv` 的定位键为：

```text
run_id + backend + operation + concurrency + repeat_index + phase
```

`bench_summary.csv` 的定位键为：

```text
run_id + backend + operation + concurrency
```

summary 中至少包含 QPS、平均延迟、P50、P95、P99、错误率、正式重复数和 success 标识；v2.2 还包含 `renewal_requests_median`、`renewal_success_requests_median`、`renewal_failed_requests_median`、`renewal_rate_median`、`renewal_success_rate_median`、`renewal_p99_ms_median` 和 `renewal_failure_rate_max`。前端图表只能消费 summary，不得重新从视觉占位数据推导曲线。

## 6. 指标定义

- QPS：`success_requests / duration_seconds`
- 平均延迟：已完成请求延迟的算术平均
- P50/P95/P99：已完成请求延迟分位数
- 错误率：`errors / total_requests`
- 超时数：客户端超时或连接失败的请求数量
- QPS 倍率：`Redis QPS / MySQL QPS`，大于 `1.00` 表示 Redis 更高
- 延迟改善：`(MySQL P99 - Redis P99) / MySQL P99`
- 续期触发率：`renewal_requests / total_requests`，当前默认目标值为 `80%`
- 续期成功率：`renewal_success_requests / renewal_requests`
- 续期 P99：仅对续期请求的端到端客户端延迟计算 P99，单位为毫秒
- 续期失败率：`renewal_failed_requests / renewal_requests`，与认证错误率分开解释
- 正式结果：两个重复的中位数；错误率使用重复批次中的最大值

## 7. 前端展示设计

### 7.1 总览

总览只显示最新正式结果：

- Hero 区显示当前聚焦阶段、批次号、样本数和胜者
- 主图显示认证阶段吞吐趋势，默认聚焦 `rate_limit`
- 指标带显示聚焦阶段 QPS、P99、错误率和本机环境
- 下方显示 P99 尾延迟趋势、QPS 倍率和三个业务阶段的并排柱状比较
- QPS 统一使用同一数据尺度，MySQL 领先时保留低于 `1.00` 的倍率和真实终点
- 没有正式结果时显示 READY 空状态，不使用旧批次或随机数据冒充当前结果

### 7.2 实验控制台

前端默认一次勾选三个认证阶段，可以调整后端、并发、请求数、重复次数、预热数量和超时。`verify` 默认携带 80% 续期请求比例和 600 秒续期池剩余 TTL；实验成功后直接加载该 run 的 summary，在当前页展示三类阶段图表和会话续期指标卡，避免用户还要去文件夹找 CSV。

### 7.3 数据库 Explorer、API Console 和健康诊断

- Explorer 展示 MySQL `tb_` 表、Redis `ntb:v2:*` Key、类型和 TTL，不显示敏感值
- API Console 支持人工创建/验签/撤销会话、发送/校验验证码和检查限流，适合答辩时做业务闭环演示
- 健康诊断分别检查 Java、MySQL、Redis、schema、结果目录和 runner，并返回可定位的失败原因
- 顶部“操作日志”按钮打开右侧消息中心，默认显示最近的业务操作，也支持按日期查询；页面切换和刷新不写入日志

## 9. v2.2 滑动续期验收口径

滑动续期不是第二种认证模式，而是 `verify` 业务阶段内部的一条条件分支。默认实验中普通 Token 约占 20%，临近过期 Token 约占 80%；普通 Token 仍然只读查询，临近过期 Token 只有剩余 TTL 不超过 `7200 × 20% = 1440 秒` 时，才尝试把过期时间推进到 `min(now + 7200 秒, issuedAt + 86400 秒)`。因此它保留了真实登录会话的“活跃用户续期、长期不活跃会话自然过期”语义，但应明确这是高活跃续期压力场景，不是所有登录流量的平均比例。

本机正式验收推荐使用：`verify`、并发 `800/1000/1500/2000`、每档 `5000` 请求、`3` 次重复、每后端 `50000` 个 Token、每后端 `5000` 次真实验证预热、`80%` 续期请求比例。80% 专项实测显示 Redis QPS 在四个档位领先 `5.1%～13.2%`，但没有形成数量级差距；若回答“为什么仍然不算碾压”，应说明完整链路还包含 HMAC、SHA-256、HTTP、线程调度和 JSON 反序列化。

## 8. 可信度边界

本实验测量的是：

```text
压测客户端 → HTTP → Spring Boot → 业务计算 → 存储访问 → 返回
```

因此结果不是 Redis 命令与 MySQL SQL 的孤立微基准。Redis 更容易在内存 Key、TTL、计数器、限流和短生命周期数据中体现优势；MySQL 仍然适合持久化、审计、事务和复杂查询。同机运行、Buffer Pool 命中和共享 Java/CPU 资源可能让 MySQL 在完整 Token 验证的个别档位接近或略高，这类结果应保留并解释，不能为了符合预期而删除。

本设计的最终目标不是证明 Redis 可以替代 MySQL，而是用同一套登录认证业务把“什么时候 Redis 更适合、为什么更适合、什么时候优势会被完整链路摊平”展示清楚。
