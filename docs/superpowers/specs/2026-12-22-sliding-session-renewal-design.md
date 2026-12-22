# TokenBench 滑动会话续期认证链路设计

- 日期：2026-12-22
- 状态：设计已获用户确认，待实现
- 适用版本：TokenBench v2.2 认证链路升级
- 关联实验：登录认证阶段 verify、rate_limit、code_verify

## 1. 背景与问题

当前 verify 阶段的链路是：HMAC 验签、计算 Token Hash、查询会话、检查撤销和过期状态。MySQL 通过 token_hash 唯一索引执行本机内存点查，Redis 通过 String Key 读取 JSON 会话。两边都只读取一次会话，不会触发会话续期，因此 Redis 的 TTL 和短生命周期状态管理优势没有完整进入 Token 验证业务。

当前压测已经增加真实验证预热、扩大 Token 池并交替执行后端，但 Token 验证阶段仍可能由 MySQL 接近或略高。这说明继续调整并发、重复次数或 Token 数量不能稳定改变结果。下一步应把认证链路升级为生产中常见的“滑动会话续期”模型，再比较两种后端在读取、过期判断和条件续期上的差异。

## 2. 目标与非目标

### 2.1 目标

1. 保留现有 HMAC-SHA256 验签、SHA-256 Token Hash、撤销检查和过期检查。
2. 增加条件滑动续期，模拟活跃登录 Session 的真实生命周期管理。
3. 让 Redis 和 MySQL 执行完全相同的业务规则，只替换存储实现。
4. 使用固定的 80% 普通验证 + 20% 续期验证工作负载，避免所有请求都被人为设置为续期。
5. 记录续期命中率、续期成功率和续期尾延迟，使性能结论可复核。
6. 保持一次实验覆盖同一登录认证场景，不新增互相割裂的展示模式。

### 2.2 非目标

- 不实现用户名密码登录、OAuth、Refresh Token 或完整身份提供商。
- 不把所有 Token 验证都改成无条件续期。
- 不通过降低 MySQL 连接池、提高 Redis 资源或删除失败样本来制造性能差异。
- 不新增业务数据库表；复用 tb_login_session.last_seen_at。
- 不改变 nosql_token_bench、tb_ 表前缀或 ntb:v2: Redis Key 前缀。

## 3. 业务规则

### 3.1 会话生命周期

| 规则 | 值 |
|---|---:|
| 空闲会话 TTL | 7200 秒 |
| 续期触发阈值 | 剩余 TTL 小于等于空闲 TTL 的 20%，即 1440 秒 |
| 绝对生命周期 | Token 签发后最多 24 小时 |
| 普通验证比例 | 80% |
| 续期验证比例 | 20% |

Token 续期后的过期时间为：

    min(now + sessionIdleTtl, issuedAt + sessionMaxLifetime)

如果计算出的新过期时间不晚于当前过期时间，则不执行续期。达到绝对生命周期上限后，Token 在当前 TTL 内仍可验证，但不再续期，过期后必须重新登录。

### 3.2 完整认证链路

    接收 Token
      ↓
    验证 HMAC 签名
      ↓
    计算 Token Hash
      ↓
    按 backend 查询会话
      ↓
    检查 revoked_at / revoked
      ↓
    检查 expires_at > now
      ↓
    检查 issued_at + 24 小时上限
      ↓
    判断是否达到续期阈值
      ↓
    必要时刷新 expires_at、last_seen_at 和 Redis TTL
      ↓
    返回认证结果与续期状态

无效、已撤销、已过期或超过绝对生命周期的 Token 不得续期。Token 当前仍有效但续期存储操作失败时，认证结果保持成功，并返回 renewed=false 与续期失败原因；续期失败作为独立指标记录，不把有效认证误报为认证失败。

## 4. 存储层设计

### 4.1 统一会话模型

现有 SessionRecord 增加可选的 lastSeenAt 字段：

    sessionId
    tokenHash
    userId
    device
    issuedAt
    expiresAt
    lastSeenAt
    revoked

issuedAt 用于计算 24 小时绝对生命周期，expiresAt 用于空闲 TTL，lastSeenAt 用于观察最后一次成功认证或续期时间。旧 Redis JSON 缺失 lastSeenAt 时按空值兼容读取，下一次写入时补齐。

### 4.2 Redis

Redis 继续使用 ntb:v2:session:{tokenHash} String Key 和 JSON 会话值。

读取流程：

1. GET 会话 JSON。
2. Java 侧完成撤销、空闲过期和绝对生命周期判断。
3. 需要续期时创建新的会话 JSON，并使用 SET key value PX ttl XX 更新已有 Key。
4. XX 保证被并发撤销删除的 Key 不会被重新创建。

不直接使用无条件 GETEX，因为必须先验证 Token 有效性，不能让已撤销或已过期的 Token 在读取时被重新续活。

### 4.3 MySQL

MySQL 继续使用 tb_login_session 的唯一 token_hash 索引查询，并读取 last_seen_at。

续期使用条件更新：

    UPDATE tb_login_session
    SET expires_at = ?, last_seen_at = ?
    WHERE token_hash = ?
      AND revoked_at IS NULL
      AND expires_at > CURRENT_TIMESTAMP(3)

Java 侧先计算不超过绝对生命周期的新过期时间，更新结果为 1 才返回 renewed=true。如果更新结果为 0，表示会话在并发撤销或过期检查中失效，不能把续期标记为成功。

### 4.4 存储接口边界

TokenStore 增加独立的续期方法，Token 业务服务负责规则判断，存储实现只负责条件写入：

    findByTokenHash(tokenHash)
    renew(session, newExpiresAt, lastSeenAt)

这样可以在不复制认证规则的前提下，分别替换 Redis 和 MySQL 的续期实现。

## 5. Benchmark 工作负载设计

### 5.1 Token 池

每个后端默认准备 50,000 个普通 Token。现有 warmup 负责创建 Token，warmup_verify 负责真实调用 /token/verify，两类预热都不进入正式汇总。

正式验证使用两个池：

- 普通池：用于 80% 请求，不触发续期条件。
- 续期池：由本机 benchmark setup API 准备到剩余 TTL 低于 1440 秒，用于 20% 请求。

续期池按每个正式重复和并发档位准备，数量至少为 ceil(requestsPerLevel × renewalRatio)，每个续期 Token 在该组测量中只作为一次续期样本使用，避免同一个 Token 第一次续期后继续被当作临近过期样本。

### 5.2 Benchmark setup API

新增本机 benchmark 专用准备接口，不对普通业务客户端开放：

    POST /api/benchmark/session/prepare-renewal

请求字段：

    backend
    userId
    count
    remainingTtlSeconds

接口使用同一套 Token 生成和存储服务创建合法 Token，并将会话准备到指定的临近过期状态，返回供 runner 使用的 Token 池。该 setup 请求不计入正式 QPS、延迟、错误率或续期成功率。

### 5.3 正式请求调度

runner 按固定模式选择 Token：每 5 个正式请求中 4 个从普通池取值，第 5 个从续期池取值，因此续期比例确定为 20%，不依赖随机数波动。

同一操作、同一并发档位和同一重复序号的两个后端仍然交替执行：

    奇数重复：MySQL → Redis
    偶数重复：Redis → MySQL

这样同时控制 Token 预热、验证预热、续期比例和后端执行顺序。

## 6. API 与结果契约

### 6.1 Token 验证响应

在现有响应基础上增加：

    valid
    backend
    renewed
    renewalStatus
    expiresAt
    verificationMs
    renewalMs

renewalStatus 至少包含：

- NOT_NEEDED
- RENEWED
- MAX_LIFETIME_REACHED
- RENEWAL_FAILED

### 6.2 Raw 与 Summary

bench_raw.csv 增加：

- renewal_requests
- renewal_success_requests
- renewal_failed_requests
- renewal_rate
- renewal_p99_ms

bench_summary.csv 对重复批次计算对应中位数，并保留最大续期失败率。正式汇总仍然只使用 phase=formal，warmup、warmup_verify 和 setup 记录不进入正式统计。

### 6.3 Manifest

manifest 增加：

    sessionIdleTtlSeconds
    sessionMaxLifetimeSeconds
    renewalThresholdRatio
    renewalRequestRatio
    verifyWarmupRequests
    backendOrder

## 7. 前端展示

实验控制台的 Run Plan 增加：

- 空闲 TTL：7200 秒
- 绝对生命周期：24 小时
- 续期阈值：20%
- 续期请求比例：20%
- Token 池：50,000 个
- 验证预热：5,000 次
- 后端调度：按重复交替执行

实验结果区域在现有 QPS、P99、倍率和业务场景图表之外，增加“会话续期表现”：

- Redis/MySQL 续期命中率
- Redis/MySQL 续期成功率
- 普通验证与续期验证的 P99 对比

总览默认仍保留三阶段认证图表，不把续期拆成新的业务页面或新的实验模式。

## 8. 异常、安全与并发处理

1. HMAC 验签失败时不得查询或续期存储。
2. 查询不到会话、会话撤销或会话过期时不得续期。
3. 绝对生命周期到达后不得继续延长 Token。
4. Redis 使用 SET ... XX，MySQL 使用带状态条件的 UPDATE，避免并发撤销后复活会话。
5. 续期失败不覆盖原始认证成功结果，但必须在响应、raw 和审计信息中区分记录。
6. 续期操作必须幂等，同一 Token 的并发续期可以得到相同或更晚的合法过期时间。
7. 不记录 Token 明文到结果文件、manifest 或操作日志。

## 9. 测试与验收

### 9.1 单元测试

- 剩余 TTL 高于阈值时返回 NOT_NEEDED。
- 剩余 TTL 低于阈值时计算正确的新过期时间。
- 新过期时间不会超过 issuedAt + 24h。
- 已撤销和已过期会话不会续期。
- Redis SET ... XX 失败时返回 RENEWAL_FAILED。
- MySQL 条件更新影响行数为 0 时返回 RENEWAL_FAILED。

### 9.2 本机联调

- MySQL 和 Redis 都能创建普通会话和续期会话。
- 续期后两边的 expiresAt 延长，Redis TTL 同步变化，MySQL last_seen_at 被更新。
- 达到绝对生命周期后不能继续续期。
- 撤销后并发续期不会恢复会话。

### 9.3 正式压测验收

默认验证参数：

    operations = verify
    concurrency = 800, 1000, 1500, 2000
    requestsPerLevel = 5000
    repetitions = 3
    warmupTokens = 50000
    verifyWarmupRequests = 5000
    renewalRequestRatio = 0.20
    backendOrder = alternating-per-repeat

验收标准：

- 两后端正式请求错误率为 0。
- 续期命中率接近配置的 20%。
- raw 中包含 warmup、warmup_verify 和 formal 三类记录。
- summary 只包含 formal 记录。
- 前端能够显示续期命中率和续期 P99。
- 结果不以“Redis 必须每档领先”为验收条件，而以业务规则一致、指标完整和差异可解释为准。

## 10. 方案取舍

### 采用：条件续期 + 80/20 混合工作负载

兼顾生产合理性、Redis TTL 特征和实验可解释性，不会把所有请求都变成续期写入。

### 不采用：每次验证无条件续期

虽然容易让 Redis 的 TTL 操作出现，但会产生不必要的写放大，不符合常见 Session 实现。

### 不采用：直接使用无条件 GETEX

如果在检查撤销和过期前刷新 TTL，可能让无效会话被重新续活，安全语义不完整。

### 不采用：继续只扩大 Token 数量或并发

这只能改变本机缓存和排队状态，不能解决当前 Redis JSON 反序列化、HTTP 和共同验签成本造成的差异，也不能作为稳定的性能结论。

## 11. 交付物

实现完成后应同步更新：

- Java TokenService、TokenStore、RedisTokenStore、MysqlTokenStore
- benchmark session fixture API
- Python runner 的续期池、调度和结果统计
- Experiment Lab 参数和结果图表
- docs/EXPERIMENT_DESIGN.md
- docs/DEMO_RUNBOOK.md
- UPGRADE_CHANGELOG.md
- 单元测试、联调记录和正式压测结果

