# TokenBench v2.2 滑动会话续期实测报告

## 1. 报告结论

本轮升级把条件滑动续期加入原有 Token 验证链路，没有另起一套认证模式。完整链路仍然是：

```text
HMAC-SHA256 验签 → SHA-256 Token hash → MySQL/Redis 查询
→ 撤销与过期判断 → 绝对生命周期判断 → 条件滑动续期 → 返回结果
```

在本机正式批次中，Redis 在四个并发档位的整体 QPS 均高于 MySQL，倍率为 `1.084～1.115`；两边的续期触发率均为 `20%`，续期成功率均为 `100%`，续期失败数均为 `0`。Redis 的续期 P99 均低于 MySQL，说明本轮新增的 TTL 续期写入路径在本机确实体现了 Redis 的低延迟优势。

这不是把结果改成“Redis 必然更快”：本轮只测 `verify` 阶段，保留了真实的 HMAC、HTTP、Java 线程调度、JSON 反序列化和后端存储访问成本。结论是“在相同完整认证链路中，加入一定比例的临近过期续期后，Redis 在本机总体和续期子指标上领先”，而不是“Redis 在所有认证阶段、所有机器上都一定领先”。

## 2. 实测环境

| 项目 | 值 |
|---|---|
| 实验批次 | `run_20261222_165354_0ac4aa` |
| Java API | `http://127.0.0.1:8081` |
| MySQL | `nosql_token_bench`，`tb_` 表前缀 |
| Redis | 本机 `localhost:6379`，Key 前缀 `ntb:v2:` |
| 操作 | `verify` |
| 并发 | `800、1000、1500、2000` |
| 每档正式请求 | `5000` |
| 正式重复 | `3` 次 |
| Token 池 | 每后端 `50000` 个 |
| Token 验证预热 | 每后端 `5000` 次真实 `/token/verify` |
| 续期请求比例 | `20%`，每五个请求中的第五个进入续期池 |
| 续期池剩余 TTL | `600 s` |
| 空闲 TTL | `7200 s` |
| 续期阈值 | 剩余 TTL `<=20%`，即 `1440 s` |
| 绝对生命周期 | `86400 s`，即 `24 h` |
| 超时 | `10000 ms` |
| 后端调度 | `alternating-per-repeat`，按重复序号交替先执行的后端 |

正式请求量为 `2 后端 × 4 档并发 × 3 重复 × 5000 = 120000`；其中续期请求量为 `24000`。另有 24 组续期 fixture setup 调用，每组准备 1000 个 Token；setup 不计入正式请求量和正式统计。

## 3. 验收检查

### 3.1 普通会话和续期会话

通过 `POST /token/create` 创建普通会话后立即验证，两个后端均返回 `NOT_NEEDED`。通过 `POST /api/benchmark/session/prepare-renewal` 准备剩余 TTL 为 600 秒的会话后验证，两个后端均返回 `valid=true`、`renewed=true`、`renewalStatus=RENEWED`。这证明续期判断发生在有效认证之后，并且没有绕过验签。

| 后端 | 普通验证 | 临近过期验证 | 撤销后验证 |
|---|---|---|---|
| MySQL | `valid=true`，`NOT_NEEDED` | `valid=true`，`RENEWED` | `valid=false`，`NOT_NEEDED` |
| Redis | `valid=true`，`NOT_NEEDED` | `valid=true`，`RENEWED` | `valid=false`，`NOT_NEEDED` |

### 3.2 安全边界

- 无效签名在访问存储前结束，不会触发续期；
- 已撤销、已过期或达到 24 小时绝对生命周期上限的 Token 不续期；
- Redis 续期使用只更新已有 Key 的 `SET ... XX` 语义，并同步刷新 TTL；
- MySQL 续期使用带 `revoked_at IS NULL` 和 `expires_at > CURRENT_TIMESTAMP(3)` 的条件更新；
- 续期写入失败只返回 `renewalStatus=RENEWAL_FAILED`，不会把本来有效的认证结果改成 `valid=false`。

## 4. 结果文件审计

| 检查项 | 实测结果 |
|---|---:|
| `bench_raw.csv` 数据行 | `28` |
| `warmup` 行 | `2` |
| `warmup_verify` 行 | `2` |
| `formal` 行 | `24` |
| `bench_summary.csv` 数据行 | `8` |
| MySQL 当前批次 `tb_benchmark_result` 行 | `28` |
| 正式错误数 | `0` |
| 正式超时数 | `0` |
| 正式续期请求数 | `24000` |
| 正式续期成功数 | `24000` |
| 正式续期失败数 | `0` |
| 续期触发率 | `20%` |
| 续期成功率 | `100%` |

`bench_summary.csv` 只包含 `formal` 行。`warmup` 和 `warmup_verify` 仍保留在 raw 中，用于解释 JVM、HTTP 连接池和后端查询的预热成本；续期 fixture setup 不单独生成 raw 行。

## 5. 正式结果

以下数值来自 `bench_summary.csv`，QPS、P99 和续期 P99 均为三次正式重复的中位数；错误率为重复批次中的最大值。

| 并发 | 后端 | QPS | P99 (ms) | Redis/MySQL QPS | 续期触发率 | 续期成功率 | 续期 P99 (ms) | 错误率 |
|---:|---|---:|---:|---:|---:|---:|---:|---:|
| 800 | MySQL | 3696.214 | 59.097 | — | 20.0% | 100.0% | 73.653 | 0.00% |
| 800 | Redis | 4096.135 | 50.507 | 1.108× | 20.0% | 100.0% | 49.646 | 0.00% |
| 1000 | MySQL | 3821.567 | 47.339 | — | 20.0% | 100.0% | 49.306 | 0.00% |
| 1000 | Redis | 4259.372 | 48.061 | 1.115× | 20.0% | 100.0% | 44.292 | 0.00% |
| 1500 | MySQL | 3964.276 | 50.855 | — | 20.0% | 100.0% | 49.645 | 0.00% |
| 1500 | Redis | 4297.200 | 43.330 | 1.084× | 20.0% | 100.0% | 42.707 | 0.00% |
| 2000 | MySQL | 3829.808 | 59.912 | — | 20.0% | 100.0% | 72.137 | 0.00% |
| 2000 | Redis | 4161.239 | 53.723 | 1.087× | 20.0% | 100.0% | 58.292 | 0.00% |

### 5.1 结果解释

1. Redis 在四个档位的整体 QPS 均领先，最明显的是并发 1000，Redis QPS 约为 MySQL 的 `1.115` 倍；这说明在本轮包含 20% 条件续期写入的完整链路中，Redis 的内存 Key 更新与 TTL 刷新没有被共同的认证开销完全抵消。
2. Redis 的续期 P99 在四个档位均低于 MySQL，差距约为 `15.2%～32.6%`；这个指标比只看总 verify QPS 更能直接说明滑动续期存储操作的差异。
3. 两边续期触发率和成功率完全一致，说明工作负载没有偏向某个后端，也没有把续期失败隐藏在普通错误率之外。
4. 1000 并发时 Redis 总体 P99 为 `48.061 ms`，略高于 MySQL 的 `47.339 ms`，但 Redis QPS 和续期 P99 仍领先。这说明吞吐、整体尾延迟和续期子路径不是同一个指标，答辩时应分别解释。

## 6. 代码和数据库验收

- `TokenServiceTest`：覆盖阈值外不续期、临近过期续期、绝对生命周期上限、撤销/过期和续期失败保持认证有效；
- `TokenStoreRenewalTest`：覆盖 MySQL 条件更新失败、Redis `SET XX` 失败和成功刷新索引/TTL；
- `BenchmarkControllerTest`：覆盖续期 fixture endpoint 的参数边界和响应契约；
- Python runner 测试：覆盖每五个请求的确定性 80/20 调度和 summary 续期字段；
- MySQL migration：已应用 `database/mysql/002_sliding_session_renewal.sql`，确认 `tb_benchmark_result` 的五个续期字段存在；
- 健康检查：`GET /api/health/ready` 返回 `UP`，Java、MySQL、Redis 和 schema 均可用。

## 7. 复现命令

```powershell
# Java 单元测试
D:\apache-maven\bin\mvn.cmd -q -Dmaven.repo.local=D:\maven-repository-tokenbench test

# Python runner 测试与语法检查
python -m unittest discover -s python-loadtest -p "test_*.py" -v
python -m py_compile python-loadtest/runner.py python-loadtest/test_runner.py

# 前端构建
Push-Location frontend
npm.cmd run build
Pop-Location

# 代码和文档空白检查
git diff --check
```

本报告中的 Token 只存在于运行时内存和 HTTP 请求体中，没有写入 CSV、manifest、报告或升级日志。
