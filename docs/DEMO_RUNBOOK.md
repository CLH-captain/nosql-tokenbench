# TokenBench v2.2 本机演示手册

本手册用于课堂现场从空闲工作区启动项目、检查环境、执行业务演示和启动缩小规模正式实验。命令默认使用本机当前端口：Redis `6379`、Java `8081`、前端 `5175`。

## 1. 演示前准备

确认以下文件存在：

- `D:\Redis\redis-server.exe`
- `D:\apache-maven\bin\mvn.cmd`
- `java-server\config\application-local.yml`

本机配置文件必须包含正确的 MySQL 密码。真实配置只保留在本机，不能提交到 Git：

```powershell
Copy-Item java-server/config/application-local.example.yml `
  java-server/config/application-local.yml
```

如果文件已经填好密码，不要再次覆盖它。

## 2. 启动服务

### 2.1 检查端口

```powershell
Get-NetTCPConnection -State Listen -LocalPort 6379,8081,5175 `
  -ErrorAction SilentlyContinue |
  Select-Object LocalAddress,LocalPort,OwningProcess
```

已有监听时不要重复启动同一个服务。8080 是其他项目端口，本项目不处理它。

### 2.2 启动 Redis

如果 6379 没有监听：

```powershell
Start-Process -FilePath 'D:\Redis\redis-server.exe' `
  -WorkingDirectory 'D:\Redis' `
  -ArgumentList '.\redis.conf' `
  -WindowStyle Hidden
```

必须以 `D:\Redis` 作为工作目录并传相对配置路径，避免 Windows/MSYS 对绝对路径进行错误转换。

### 2.3 构建并启动 Java

```powershell
Set-Location java-server
D:\apache-maven\bin\mvn.cmd clean package -DskipTests
java -jar target/token-bench-1.0.0.jar --server.port=8081
```

Java 启动后保持这个窗口运行。若只想看日志，可以另开 PowerShell 窗口执行检查，不要在该窗口继续输入命令。

### 2.4 启动前端

另开 PowerShell：

```powershell
Set-Location frontend
npm install
npm run dev -- --port 5175
```

依赖已安装时可以跳过 `npm install`。浏览器打开：

```text
http://127.0.0.1:5175/
```

## 3. 启动后检查

```powershell
Invoke-RestMethod http://127.0.0.1:8081/api/health/ready
Invoke-RestMethod http://127.0.0.1:8081/api/explorer/overview
```

如果 ready 不是 `UP`，先进入前端“健康诊断”查看 Java、MySQL、Redis、正式表、结果目录和 runner 的具体错误，不要直接启动压测。

## 4. 推荐演示顺序

### 4.1 总览

打开“总览”页面，说明：

- `LIVE DATA` 代表页面读取了 Java 结果接口；
- `READY` 代表当前还没有接入本次工作区的正式结果，不使用旧批次或随机预览冒充当前实验；Java 和结果文件可用后会切换为 `LIVE DATA`；
- QPS、P50/P95/P99、QPS 倍率、业务场景图、错误率和最近实验都来自正式结果文件或数据库索引。

### 4.2 API Console

依次演示：

1. 选择 Redis 创建会话；
2. 用返回的 Token 执行验证；
3. 执行撤销，再次验证观察 `valid=false`；
4. 把 backend 改成 MySQL 重复创建和验证；
5. 可选演示验证码 TTL 和限流窗口。

这部分适合讲解两种后端的业务接口共用一套 Java 安全链路，差异只发生在存储层。

### 4.3 Database Explorer

说明两列数据：

- MySQL 侧展示 `nosql_token_bench` 的 `tb_` 表、精确行数和列定义；
- Redis 侧只展示 `ntb:v2:*` 项目 Key 的脱敏结构、类型和 TTL；
- 表结构和 Redis Key 列表内部有独立滚动区域，不需要一直拖动整页；
- Explorer 不展示 Token 明文和敏感存储值。

### 4.4 Health

遇到任何问题先看 Health，不先猜配置。页面会把问题拆成 Java、MySQL、Redis、schema、结果目录和 runner 六个检查项。

### 4.5 项目操作日志

顶部右侧的“操作日志”按钮会从右侧滑出消息中心，不会把日志卡片固定塞在页面内容里。默认显示最近发生的操作，用户也可以选择日期查看当天记录。

日志只记录有业务意义的动作：

- API Console 中创建、验签查询、撤销会话；
- 验证码发送/校验和限流检查；
- 启动、完成、失败或取消一场对比实验。

页面切换、刷新 Explorer、打开日志抽屉等导航动作不记录，避免消息中心被无意义事件淹没。后端接口为 `GET /api/activity`，日期筛选形式为 `GET /api/activity?date=YYYY-MM-DD`。

## 5. 从前端启动实验

在“实验控制台”选择：

- 后端：MySQL + Redis；
- 操作：Token 验证 + 登录限流 + 验证码校验；
- 并发：`10, 50, 100, 200, 400, 600, 800, 1000, 1500, 2000`；
- 每档正式请求：`2,000`；
- 重复次数：`2`；
- Token 池预热：每个后端 `50,000` 个；
- Token 验证预热：每个后端 `5,000` 次真实 `/token/verify`；
- Token 会话续期：仅 `verify` 阶段启用，默认正式请求中 `80%` 使用续期池；
- 续期池：每个后端按正式请求数的 `80%` 准备剩余 TTL `600 s` 的 Token；
- 续期策略：空闲 TTL `7200 s`、续期阈值 `20%`、绝对生命周期 `24 h`；
- 后端调度：按重复序号交替执行，避免固定先后顺序影响结果；
- 超时：`10,000 ms`；
- 保留并排除预热：开启；
- 验证码固定测试码：`123456`，TTL：`300 s`。

点击“启动真实实验”后，页面会轮询该 runId 的状态。执行期间不要同时启动第二个实验，也不要在 Redis 或 MySQL 中手工删除项目生成数据。

如果只是先确认课堂机器能跑通，可用更小配置：

- 并发：`10, 50`；
- 每档请求：`100`；
- 重复：`1`；
- 预热：`50`。

小配置只用于链路确认，正式展示差异建议使用默认配置；如果本机内存或执行时间不足，可优先把 Token 池降到 `20,000`，但应保留真实验证预热和交替后端调度。

### 5.1 滑动续期链路验收

滑动续期仍然是完整 `verify` 链路的一部分，不需要切换到第二个实验模式。可以在 API Console 或 PowerShell 中先准备一个剩余 TTL 为 600 秒的会话：

```powershell
$fixture = Invoke-RestMethod -Method Post `
  -Uri 'http://127.0.0.1:8081/api/benchmark/session/prepare-renewal' `
  -ContentType 'application/json' `
  -Body (@{backend='redis'; userId=10001; device='bench-renewal'; count=1; remainingTtlSeconds=600} | ConvertTo-Json)
```

随后把 `$fixture.tokens[0].token` 放入 `/token/verify?backend=redis` 请求。正常验收应看到 `valid=true`、`renewed=true`、`renewalStatus=RENEWED`，并且返回的 `expiresAt` 晚于 fixture 的原过期时间。普通 `/token/create` 后立即验证应为 `renewalStatus=NOT_NEEDED`；撤销后再次验证应为 `valid=false`，且不发生续期。MySQL 只需把 `backend` 改为 `mysql` 重复同样检查。

续期 fixture API 只负责准备测试数据，不写入 raw/summary；正式 runner 使用确定性累积分配约 `80%` 续期请求和 `20%` 普通请求，并把续期请求数、成功率、失败率和续期 P99 单独记录。

## 6. 结果查看与解释

实验成功后：

1. 回到总览查看 QPS 趋势、P99 尾延迟趋势、Redis/MySQL QPS 倍率和错误率；
2. 在总览的“业务场景对比”中切换 `Token 验证`、`登录限流`、`验证码校验` 和并发档位，说明 Redis 在不同认证阶段的优势并不相同；
3. 到最近实验查看 runId 和状态；
4. 到 Database Explorer 说明结果索引已经落入 `tb_benchmark_run` / `tb_benchmark_result`；
5. 如果从实验控制台刚完成一场实验，直接在页面下方查看该 run 的三类图表；
6. 使用 [正式压测报告](FORMAL_BENCHMARK_REPORT.md) 中的表格解释本机真实差异；
7. 重点展示登录限流和验证码校验中 Redis 的领先，再说明完整 `verify` 链路在个别档位会接近或略低，避免把实验结论讲成绝对规律。

这里的“Redis 可能不如 MySQL”并不表示实验设计相反。当前实验测量的是完整业务链路，而不是单独比较 Redis 命令和 MySQL SQL。MySQL 的索引、Buffer Pool 和连接池可能让同机点查很快；Redis 则会受到 Java/HTTP 调度、多个命令和本机资源竞争影响。答辩时可以进一步说明，Redis 更容易在独立数据库服务、纯 KV 读写、TTL/计数器/限流、多个客户端高并发和批量/流水线场景中拉开差距。

如果需要说明系统行为，可以点击顶部“操作日志”，展示刚刚进行过的 API 演示和实验操作，以及按日期筛选的效果。

正式续期验收批次可使用缩小但能拉开并发差异的配置：仅选择 `verify`，并发 `800、1000、1500、2000`，每档请求 `5,000`，重复 `3` 次，Token 池 `50,000`，真实验证预热 `5,000`，续期比例 `80%`，续期池剩余 TTL `600 s`。验收时应同时检查 `renewal_rate≈0.80`、续期失败率、`renewal_p99_ms` 以及总 QPS/P99，不应只看一个胜负数字。

## 7. 停止本项目服务

先定位端口对应进程：

```powershell
Get-NetTCPConnection -State Listen -LocalPort 6379,8081,5175 `
  -ErrorAction SilentlyContinue |
  Select-Object LocalPort,OwningProcess
```

只停止确认属于 TokenBench 的进程：

```powershell
Stop-Process -Id <Java_PID> -Force
Stop-Process -Id <Vite_PID> -Force
Stop-Process -Id <Redis_PID> -Force
```

不要停止占用 8080 的无关项目。Redis 进程停止前会保留其当前数据文件，课堂演示结束后不需要删除 MySQL 数据库或 Redis 数据。

## 8. 相关文档

- [正式压测报告](FORMAL_BENCHMARK_REPORT.md)
- [结果数据字典](RESULT_DATA_DICTIONARY.md)
- [联调与冒烟报告](SMOKE_TEST_REPORT.md)
- [实验设计](EXPERIMENT_DESIGN.md)
- [滑动续期实测报告](TEST_REPORT_SLIDING_RENEWAL.md)
- [80%续期专项报告](TEST_REPORT_SLIDING_RENEWAL_80.md)
- [升级日志](../UPGRADE_CHANGELOG.md)
