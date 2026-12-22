# TokenBench 升级日志

本文件记录升级过程中已经实际发生的设计、原型和代码变化。正式业务开发开始前，任何视觉、数据结构、接口或实验参数的变化都必须先在设计讨论中确认，再在这里追加记录。

## 当前状态

- 项目阶段：v2.2 真实业务接口 + 本机实验执行器 + 滑动会话续期 + 前端联调与正式压测完成阶段
- 生产业务代码：前端工作台、MySQL schema、Java 双后端业务链路、健康诊断、实验生命周期 API 和 Python 双层结果执行器已落地；已完成一批可复核的缩小规模正式压测，未运行原计划更重的默认大实验
- 当前原型：`frontend/design-preview.html`
- 当前正式页面：`frontend/src/App.vue`、实验控制台、数据库 Explorer、API Console、健康诊断和样式系统
- 原型数据：`frontend/src/data/previewData.js` 仍作为 Java 未启动时的降级展示；Java 可用且存在结果文件时，Overview 自动读取真实结果并标注 `LIVE DATA`
- 真实数据库：`nosql_token_bench` 已在本机初始化，20 条演示用户种子已写入
- Redis：已使用 `D:\Redis\redis.conf` 启动并监听 6379
- Java：已启动本项目 jar，当前因 8080 被其他项目占用而运行在 8081
- 真实压测：已完成最终缩小规模批次 `run_20261221_163515_3d5b15`；双后端业务 smoke test、结果审计和正式报告已完成
- 操作日志：已复用 `tb_login_audit` 提供最近操作和按日期筛选，前端通过右侧抽屉展示消息中心

## 设计决策记录

### DEC-UI-001：前端视觉方向

- 日期：2026-12-20
- 来源：用户要求前端风格参考 Harness / Claude，并要求页面大气、留白充分、支持分模块导航。
- 选择：采用“Claude 式清爽内容区 + Harness 式工程控制台结构”。
- 具体设计：
  - 温和的米灰画布，白色内容面板；
  - 左侧固定导航栏；
  - 内容区使用较宽留白，不堆叠密集 KPI；
  - Redis 使用珊瑚红，MySQL 使用蓝色，紫色用于主操作和实验状态；
  - 使用无衬线正文和等宽数据字体；
  - 卡片圆角克制，边框轻量，不使用传统大屏的高饱和渐变。
- 目的：让页面更像可操作的工程实验台，而不是一次性展示模板。

### DEC-UI-002：原型页面范围

- 日期：2026-12-20
- 选择的页面：
  1. `Overview`：实验总览、核心指标、趋势和最近批次；
  2. `Experiment Lab`：配置后端、操作、并发、重复次数和数据准备；
  3. `Database Explorer`：Redis Key、TTL、数据类型和 MySQL 表；
  4. `API Console`：现场调用业务 API 并查看响应；
  5. `Health`：Java、Redis、MySQL 和实验执行器状态。
- 目的：覆盖课程要求中的 UI、数据库结构、API 调用、后端环境和现场演示闭环。

## 实际变更

### CHG-UI-001：创建前端视觉原型

- 日期：2026-12-20
- 类型：设计原型，不是生产功能升级
- 新增文件：`frontend/design-preview.html`
- 具体变化：
  - 创建 TokenBench v2.1 的单页视觉原型；
  - 实现左侧导航和五个页面之间的切换；
  - 加入 Overview 的读取吞吐趋势图、指标卡和实验批次列表；
  - 加入 Experiment Lab 的实验参数配置界面和运行计划摘要；
  - 加入 Database Explorer 的 Redis Key/TTL/类型展示和 MySQL 表列表；
  - 加入 API Console 的请求参数和响应预览；
  - 加入 Health 的 Java、Redis、MySQL 状态卡和诊断详情；
  - 所有按钮目前只展示原型提示，不调用真实 API，不写数据库，不启动压测。
- 预览地址：`http://127.0.0.1:5173/design-preview.html`
- 验证：已在浏览器中打开并检查 Overview、Experiment Lab、Database Explorer、Health 页面导航和内容可见性。
- 结论：等待用户确认视觉方向后，才进入 Vue 正式页面实现。
- 回滚方式：删除 `frontend/design-preview.html`，不会影响当前 `frontend/src` 业务页面。

### DEC-UI-003：参考 Hermes 的视觉语言，而非复制页面布局

- 日期：2026-12-20
- 来源：用户补充了 Hermes Agent 工作台截图，并明确说明只参考 UI 设计风格，页面布局由 TokenBench 自己安排。
- 选择：保留 TokenBench 的业务导航和页面分工，只吸收 Hermes 的视觉语言。
- 具体视觉语言：
  - 白色主画布和细网格背景；
  - 黑色主文字和方形主操作按钮；
  - 细边框、极少圆角、无装饰性渐变；
  - 等宽小字号用于状态、批次、Key、实验参数；
  - 大标题和明确的工程区块标记；
  - 颜色只用于状态和 Redis/MySQL 对比，不作为大面积装饰。
- 明确不复制：Hermes 的具体菜单、文案、工作区业务和页面结构。

### CHG-UI-002：将视觉原型调整为 Hermes-inspired 方向

- 日期：2026-12-20
- 类型：视觉原型迭代，不是生产功能升级
- 修改文件：`frontend/design-preview.html`
- 具体变化：
  - 将画布改为白底细网格，取消原先偏 SaaS 的暖灰卡片视觉；
  - 侧栏、顶部栏和内容面板改为细线框和近乎方形的工程工作台风格；
  - 主按钮改为黑色方形按钮，状态色和对比色保持克制；
  - 标题、批次、Key、实验参数和状态文本增加等宽字体层级；
  - 去除 Hero 区域的装饰性圆环，保留 TokenBench 自己的实验指标和业务内容；
  - 保留原型的五个业务页面和导航，不复制参考图的具体布局。
- 验证：重新打开 `http://127.0.0.1:5173/design-preview.html`，页面可正常加载，五个页面导航仍然可用。
- 结论：等待用户确认 Hermes-inspired 视觉方向后，才进入 Vue 正式页面实现。

### DEC-UI-004：加强层次感和动态反馈，但不制造“真实压测”错觉

- 日期：2026-12-20
- 来源：用户反馈上一版与原版差异不明显、页面层次感不足，希望页面更大气、更有活力，并增加动态效果。
- 问题定位：上一版 Hermes 样式写在基础样式之前，部分关键样式被后续基础 CSS 覆盖，最终只表现为轻微的颜色和边框变化。
- 选择：把新的视觉方向放在最终 CSS 层；采用“浅色工程工作区 + 深色实验舞台 + 高亮状态线”的结构，让 Overview 的主次层级在第一屏内清晰可见。
- 动效原则：
  - 动效服务于状态感知，不使用无意义的连续炫技动画；
  - 图表绘制、运行信号、状态灯和页面入场用于表达“实验台正在工作”；
  - QPS、P99 和倍率的轻微变化只属于预览演示，并保留 `PREVIEW DATA` 说明；
  - 支持 `prefers-reduced-motion`，用户关闭系统动效时会降级为静态展示。

### CHG-UI-003：完成第二轮视觉层次与动态效果升级

- 日期：2026-12-20
- 类型：视觉原型迭代，不是生产功能升级
- 修改文件：`frontend/design-preview.html`
- 视觉层次变化：
  - 将最终视觉样式移动到基础样式之后，避免 Hermes 方向被覆盖；
  - 增加全屏细网格和留白，扩大页面标题，形成“页面标题 → 核心舞台 → 信号条 → 指标带 → 详情面板”的阅读顺序；
  - Overview 的核心 Hero 改为深色实验舞台，加入网格纹理、扫描线、轨道圆环和 Redis 红色信号点；
  - 统计卡改为四列分隔带，并分别使用 Redis、MySQL、成功率和环境四种顶部识别线；
  - Experiment Lab 使用白色配置区配黑色 Run Plan 结果区，增强控制区和结果区的对照；
  - 导航激活态加入黑色块、红色侧边识别线和轻微位移动效；
  - 面板、列表和表格增加悬停反馈，避免页面看起来是静态 PPT。
- 动态效果：
  - 顶部显示 `LOCAL / SIMULATION`、`FEED ACTIVE` 和实时本机时钟；
  - Hero 下增加 `RUNNER READY · PREVIEW STREAM` 信号条和流动扫描线；
  - Hero 的倍率、Redis QPS、P99 延迟每 4.2 秒做小幅预览波动；
  - 吞吐曲线进入页面时执行绘制动画，数据点做轻微脉冲；
  - 页面切换、面板入场、状态灯、按钮悬停和卡片悬浮均增加动效；
  - 增加系统减少动效设置的兼容规则。
- 明确边界：本次动态效果没有调用后端、Redis、MySQL 或压测执行器；所有变化仅用于展示最终产品应有的动态反馈形态。
- 验证：已刷新 `http://127.0.0.1:5173/design-preview.html`，检查 Overview 和 Experiment Lab，确认深色 Hero、信号条、动态时钟、指标变化、导航切换和 Run Plan 区域可见。
- 结论：等待用户确认“大气 + Hermes-inspired + 动态工程台”的整体方向后，再进入 Vue 正式页面实现。

### DEC-UI-005：降低 Hero 黑色面积，保留小范围视觉锚点

- 日期：2026-12-20
- 来源：用户反馈大面积黑色 Hero 与白色工作区冲击过强，虽然有感觉，但视觉突兀；同时认可其余层次和动态效果。
- 选择：不推翻本轮层次结构，只把黑色从整块 Hero 背景收缩为右侧的核心倍率卡。
- 设计理由：
  - Hermes 风格的重点是白色工作区中的少量强识别元素，而不是整页大面积深色；
  - 保留小黑卡可以继续承担“核心实验结果”的视觉锚点；
  - 白色 Hero 能与细网格背景自然融合，减少页面的色彩断层；
  - 红色偏移阴影继续保留 TokenBench 的实验信号感，但不再让黑色成为第一视觉重量。

### CHG-UI-004：将 Hero 从深色整块改为白底 + 小黑卡

- 日期：2026-12-20
- 类型：视觉原型迭代，不是生产功能升级
- 修改文件：`frontend/design-preview.html`
- 具体变化：
  - Hero 主容器改为白底、细边框和浅网格纹理；
  - Hero 标题、说明和实验批次信息恢复黑色/灰色文字层级；
  - 右侧倍率区域保留为独立的深色小卡，限制在约 300px 宽度；
  - 小卡保留轨道圆环、红色状态点、倍率动态和红色偏移阴影；
  - Hero 高度和内部间距同步收紧，避免黑色小卡再次形成大面积压迫感；
  - 没有删除扫描线、信号条、时钟、曲线绘制、数字波动和悬停反馈。
- 验证：刷新 `http://127.0.0.1:5173/design-preview.html`，确认 Overview 显示为白色 Hero + 右侧黑色倍率卡，页面动态效果和指标带仍可见。
- 结论：当前视觉方向为“白色工程工作区 + 黑色局部结果卡 + Redis 红色信号”，等待用户确认后再进入正式页面实现。

### DEC-UI-006：将剩余大面积深色区域改为浅色数据表面

- 日期：2026-12-20
- 来源：用户继续指出 Overview 的吞吐图表和 Experiment Lab 的 Run Plan 仍然是大面积黑色，与白色工作区不协调。
- 选择：继续保留“白色工作区 + 局部重点色”的方向，不再使用大面积黑色作为容器背景。
- 具体安排：
  - 吞吐图表使用浅灰数据画布，保留 Redis 红线、MySQL 蓝色虚线和动态绘制效果；
  - Run Plan 使用浅灰绿色工程卡，使用红色左边线作为状态识别；
  - 黑色仅保留给运行按钮、主导航激活态和少量文字，不再作为整块内容背景。

### CHG-UI-005：柔化吞吐图表和 Run Plan

- 日期：2026-12-20
- 类型：视觉原型迭代，不是生产功能升级
- 修改文件：`frontend/design-preview.html`
- 具体变化：
  - 将 Overview 的吞吐图表背景从深黑改为浅灰绿色，并将网格线改为低对比度灰线；
  - 保留图表曲线的红/蓝对比、入场绘制动画和端点脉冲；
  - 将 Experiment Lab 的 Run Plan 从黑色卡片改为浅灰绿色工程卡；
  - Run Plan 增加细边框、红色左边线、浅色网格纹理和柔和偏移阴影；
  - Run Plan 内部文字恢复黑灰层次，运行按钮保留黑色以表达主操作；
  - 未修改实验配置字段、页面导航、动态信号条和预览数据边界。
- 验证：刷新页面并分别检查 Overview 图表区域和 Experiment Lab，确认两处不再出现大面积黑色容器，布局和交互入口仍可见。
- 结论：当前页面的深色元素已经收缩为导航激活态、Hero 右侧倍率卡和少量主操作按钮。

### DEC-UI-007：从静态视觉原型进入 Vue 正式页面骨架

- 日期：2026-12-20
- 来源：用户确认当前设计方案可以开始正式实现。
- 选择：先完成前端工作台壳层和 Overview 页面，不在本阶段接入 Java、Redis、MySQL 或真实压测。
- 实施顺序：
  1. 全局工作台壳层：左侧导航、顶部状态栏、页面容器；
  2. Overview：Hero、预览信号条、指标带、吞吐图表、最近实验；
  3. 其他四个页面保留正式导航和结构占位；
  4. 后续再按页面逐个接入真实配置、查询和诊断接口。
- 目的：先验证正式 Vue 页面与已确认视觉方案的一致性，避免视觉、接口和数据库改动混在同一个阶段中。

### CHG-UI-006：创建 Vue 工作台壳层与 Overview 正式页面

- 日期：2026-12-20
- 类型：正式前端骨架实现，尚未接入生产业务数据
- 新增文件：
  - `frontend/src/data/previewData.js`：集中存放导航、Overview 预览数据和其他页面占位配置；
  - `frontend/src/components/AppShell.vue`：统一侧栏、顶部栏、环境状态和页面插槽；
  - `frontend/src/components/OverviewPage.vue`：正式 Overview 页面组件；
  - `frontend/src/components/ThroughputChart.vue`：Redis/MySQL 吞吐趋势 SVG 图表组件；
  - `frontend/src/components/PlaceholderPage.vue`：实验控制台、Explorer、API Console、健康诊断的结构占位组件。
- 修改文件：
  - `frontend/src/App.vue`：从旧的 API 拉取单页改为 Vue 工作台入口、页面切换和预览动态状态；
  - `frontend/src/style.css`：替换旧蓝色 Dashboard 样式，建立 TokenBench v2.1 视觉变量、网格背景、线框组件、局部黑色重点卡、Redis/MySQL 颜色和动效；
  - `frontend/index.html`：页面标题改为 `TokenBench · Auth Performance Lab`。
- 功能变化：
  - 默认进入总览页；
  - 左侧五项导航可以切换 Overview 和四个正式结构占位页；
  - 顶部显示 `LOCAL / SIMULATION`、`FEED ACTIVE`、实时本机时钟和 `UI PREVIEW`；
  - Overview 的 Redis QPS、P99 和倍率每 4.2 秒做预览级轻微波动；
  - “查看变更日志”按钮显示日志提示，不访问外部接口；
  - 其他页面明确显示 `NEXT IMPLEMENTATION`，避免把占位页面误解为已完成业务功能。
- 明确未做：未调用 `/api/bench/results`，未修改 Java 后端、Redis、MySQL、压测脚本和数据库结构。
- 验证：
  - `npm run build` 通过，Vite 产物生成成功；
  - 在 `http://127.0.0.1:5173/` 检查 Overview 页面可见；
  - 检查“总览 → 实验控制台 → 总览”导航切换；
  - 检查窄视口下侧栏收缩、Hero 改为可用的两列/单列布局，未发现明显横向溢出；
  - 浏览器控制台错误数为 0。
- 回滚方式：恢复 `frontend/src/App.vue`、`frontend/src/style.css`、`frontend/index.html`，并删除新增的 `src/components` 和 `src/data/previewData.js` 文件；`design-preview.html` 仍保留作视觉参考，不参与正式入口。

### PLAN-UI-008：准备 v2.1 全量后续实施计划

- 日期：2026-12-21
- 来源：用户要求把后面的工作整体准备清楚，但暂时不按步骤继续开展。
- 新增文件：`docs/plans/2026-12-21-tokenbench-v2-1-upgrade.md`
- 计划覆盖范围：
  - `nosql_token_bench` 数据库和 `tb_` 前缀表结构；
  - Redis `ntb:v2:` Key 设计和 TTL；
  - Java 双后端路由、会话/验证码/限流/审计业务模块；
  - Java 健康诊断和本机实验执行器；
  - Python `bench_raw.csv`、`bench_summary.csv`、`bench_manifest.json` 三层结果产物；
  - 预热 Token 保留但排除正式统计；
  - Vue Experiment Lab、Database Explorer、API Console、Health 页面；
  - 结果查询、历史批次、报告图表、测试和现场演示手册。
- 重要设计冻结：
  - MySQL 正式数据库为 `nosql_token_bench`；
  - 正式表名统一使用 `tb_` 前缀；
  - benchmark 使用同一安全校验链路，显式传 `backend=mysql|redis`，不通过重启服务切换；
  - 并发档位为 `[1,10,50,100,200,500]`，每档 10,000 请求、3 次重复、5,000 Token 预热；
  - 同一时间只允许一个实验执行器运行；
  - 旧 `token_bench`、`login_token`、`bench_result.csv` 只作为 legacy，不直接删除。
- 明确边界：本次只创建计划，没有执行计划中尚未完成的 Java、数据库、Redis、Python 或前端业务任务。

### CHG-BE-009：落地 v2.1 MySQL schema、双后端路由和安全会话基础

- 日期：2026-12-21
- 来源：用户确认设计方案并要求开始本轮优化；本轮范围限定为后端基础，不提前执行完整压测。
- 目标：把已冻结的数据库名称、表前缀、Redis Key 前缀、请求级后端选择和统一安全校验链路落成可继续开发的代码基础。
- 新增文件：
  - `database/mysql/001_schema.sql`：创建 `nosql_token_bench` 和 7 张 `tb_` 表，包括用户、会话、验证码、限流、审计、实验批次和实验结果；脚本使用 `IF NOT EXISTS`，不主动删除已有对象；
  - `database/mysql/002_seed.sql`：注入 20 个可重复使用的演示用户，用户 ID 为 `10001` 至 `10020`；
  - `tools/seed_data.py`：通过 `/token/create` HTTP 接口为 MySQL/Redis 生成会话样本，默认 5,000 条/后端，复用 20 个演示用户并生成 `tools/seed_manifest.json`；脚本不直连数据库；
  - `java-server/src/main/java/com/example/tokenbench/store/BackendType.java`：统一解析 `mysql|redis` 后端标识；
  - `java-server/src/main/java/com/example/tokenbench/store/SessionRecord.java`：统一会话记录模型；
  - `java-server/src/main/java/com/example/tokenbench/store/TokenStoreRouter.java`：请求级路由到 MySQL 或 Redis 实现；
  - `java-server/src/test/.../BackendTypeTest.java`、`TokenServiceTest.java`：覆盖后端解析、正常创建/验证和无效签名短路。
- 修改文件：
  - `TokenStore.java`：从旧的字符串读写改为 `SessionRecord`、按 token hash 查询和撤销操作；
  - `MysqlTokenStore.java`：使用 `tb_login_session`，以唯一 `token_hash` 等值查询，撤销写入 `revoked_at`；
  - `RedisTokenStore.java`：使用 `ntb:v2:session:{tokenHash}` 存 JSON 会话，设置会话 TTL，并维护带 TTL 的用户会话 Sorted Set；
  - `TokenService.java`：创建、验证、撤销统一经过选定后端；验证先 HMAC 验签，再 hash 查询，最后判断撤销和过期；返回后端、会话和验证耗时；
  - `TokenController.java`：`/token/create`、`/token/verify`、`/token/revoke` 支持可选 `backend` 参数；默认演示用户改为已注入的 `10001`；
  - `application.yml`：默认 Redis、7200 秒会话 TTL、`ntb:v2:` 前缀、`nosql_token_bench` 数据源、双结果文件路径和适配 500 并发的 Tomcat/连接池配置；密码只从环境变量读取，缺省为空；
  - `BenchResultController.java`：结果接口优先读取 `bench_summary.csv`，没有汇总时回退 `bench_raw.csv`；重置只删除 v2.1 三个产物，不删除 legacy `bench_result.csv`；
  - `java-server/src/main/resources/schema.sql`：改为项目根目录可执行的兼容入口，依次 `SOURCE` 两个 MySQL 脚本；
  - `README.md`：同步新数据库、接口、结果文件和启动方式。
- 接口口径：
  - `POST /token/create?backend=mysql|redis&userId=10001&device=web`；
  - `POST /token/verify?backend=mysql|redis`，请求体 `{"token":"..."}`；
  - `POST /token/revoke?backend=mysql|redis`，请求体 `{"token":"..."}`；
  - `GET /token/info?backend=mysql|redis`；
  - `GET /api/bench/results`；`POST /api/bench/reset`。
- 设计边界：本轮只实现会话 Token 基础，不宣称验证码、限流、审计、健康诊断和正式实验执行器已经完成；这些内容仍按全量计划后续接入。
- 验证结果：
  - 已完成源码交叉检查，旧 `TokenStore` 方法引用已清理；
  - `python -m py_compile tools/seed_data.py` 通过；随后清理了生成的 `__pycache__`；
  - `npm run build` 在 `frontend` 目录通过，Vite 产物正常生成；
  - 初次 YAML 解析发现 `ntb:v2:` 的末尾冒号未加引号，已修复为带引号的字符串，并用 PyYAML 复验通过；
  - 当前机器命令行未发现 `mvn`/`mvnw`；使用 JDK 24 和本地 Maven 缓存做源码编译尝试时，缓存缺少 `spring-data-redis` 中的 `StringRedisTemplate` 类，因此 Java 单元测试和完整构建仍未完成；没有把该阻塞误报为测试通过；
  - 在不依赖 Redis 客户端类的源码范围内，`BackendType`、`SessionRecord`、`TokenStore`、`MysqlTokenStore` 和 `BenchResultController` 已用 `javac --release 21` 编译通过；
  - MySQL 8.0.43 客户端可用，3306 端口可达，但 `root` 需要密码且本环境没有 `MYSQL_PASSWORD`，因此没有猜测密码或执行 schema；
  - 6379 未检测到可用 Redis 监听，现有 `redis-cli.exe` 还遇到 Windows `NtCreateDirectoryObject ... 0xC0000022` 启动错误；本轮没有擅自启动或修改系统服务；
  - 数据库脚本和 Redis Key 代码已完成，待本机凭据与服务可用后执行一次真实 smoke test。

### CHG-DOC-010：补充 v2.1 实验设计文档

- 日期：2026-12-21
- 新增文件：`docs/EXPERIMENT_DESIGN.md`。
- 内容：明确实验问题、控制变量、业务场景、`bench_raw.csv`/`bench_summary.csv`/`bench_manifest.json` 三层产物、预热排除规则、指标定义、解读边界和五个前端模块的真实数据口径。
- 作用：把之前的讨论结论从计划文件中单独提炼为实验基线，后续代码和汇报材料不得悄悄改变这些参数。

### CHG-CONFIG-011：增加本机密码配置入口并绑定现有 Redis 目录

- 日期：2026-12-21
- 来源：用户提供 Redis 安装目录 `D:\Redis`，要求 MySQL 密码由用户自行填入配置文件；用户明确要求任何缺失依赖安装前先征求意见。
- 新增文件：`java-server/config/application-local.yml`。
- 修改文件：`java-server/src/main/resources/application.yml`、`README.md`。
- 具体变化：
  - `application.yml` 增加 `optional:file:./config/application-local.yml` 导入；从 `java-server` 目录启动时会自动读取本机配置；
  - `application-local.yml` 预留 `spring.datasource.password`，当前值是明显的中文占位文字，用户只需把它替换为真实 MySQL root 密码；
  - Redis 配置绑定到 `127.0.0.1:6379`，默认密码为空，匹配现有 `D:\Redis\redis.conf` 未启用 `requirepass` 的状态；
  - README 增加 `D:\Redis\start.bat`/`redis-server.exe` 启动说明和密码填写位置；
  - 已确认 `D:\Redis` 中已有完整 Redis 程序，不重复安装 Redis；
  - 直接执行现有 `redis-server.exe --version` 和 `redis-cli.exe --version` 时，当前受限执行环境返回 Windows `NtCreateDirectoryObject ... 0xC0000022`；这属于运行权限限制，不判定为 Redis 文件缺失；
  - 当前缺少 Maven 或完整 Maven 依赖缓存，尚未安装任何软件，等待用户选择安装方案后再处理。

### CHG-ENV-012：安装 Maven、落地本机依赖并完成双后端 smoke test

- 日期：2026-12-21
- 来源：用户已填好 MySQL 密码，并明确允许将缺失组件安装到 D 盘根目录。
- 环境安装：
  - 从 Apache Maven 官方下载页获取 Maven 3.10.3 binary zip；
  - 下载文件 SHA-512 与官方 `.sha512` 文件一致后才解压；
  - 安装目录：`D:\apache-maven`；
  - 没有修改系统 PATH，项目内验证统一使用 `D:\apache-maven\bin\mvn.cmd`；
  - Maven 拉齐了 Spring Boot、Spring Data Redis、MySQL Connector、Surefire、Mockito 等 `pom.xml` 依赖；安装过程中的临时压缩包和工作区解压目录已清理。
- 测试稳定性修复：
  - 新增 `java-server/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker`，指定 `mock-maker-subclass`，避免当前 JDK 24/中文用户目录下 Byte Buddy agent 外部自附加失败；
  - 调整 `TokenServiceTest`：只在需要的测试中配置 mock，修正路由调用次数断言；
  - `mvn test` 结果：4 个测试通过、0 失败、0 错误；
  - `mvn package -DskipTests` 结果：构建成功，生成 `java-server/target/token-bench-1.0.0.jar`。
- 本机数据库和服务：
  - 使用 `java-server/config/application-local.yml` 中的密码连接 MySQL；密码未输出到日志；
  - 执行 `java-server/src/main/resources/schema.sql` 成功，`nosql_token_bench` 已创建/更新，`tb_user_account` 查询到 20 条种子用户；脚本没有 DROP 操作；
  - 发现绝对路径传给 `D:\Redis\redis-server.exe` 会被 Redis Windows/MSYS 层误转换为 `/Redis/...`，改为在 `D:\Redis` 工作目录使用相对参数 `.\redis.conf` 后启动成功；Redis 8.10.1 监听 6379，当前配置未启用密码；
  - 8080 已被另一项目 `D:\文档\机器学习\动手学机器学习教学\ML_Final_work\frontend` 的 `node.exe` 占用；未停止无关进程，本项目临时使用 `--server.port=8081` 启动；
  - Java 日志确认 MySQL Hikari 连接成功，Tomcat 8081 启动成功。
- 双后端 smoke test（Java 8081）：

  | 后端 | `/token/info` | 创建 | 验证 | 撤销后验证 |
  |---|---|---|---|---|
  | MySQL | `UP` | 成功 | `valid=true` | `valid=false` |
  | Redis | `UP` | 成功 | `valid=true` | `valid=false` |

- 结论：本轮的双存储路由、MySQL schema、Redis TTL 存储、安全验证链路和本机启动链路已经从源码校验推进到真实服务验证；正式大规模压测仍保留到后续实验执行器完成后进行。

### CHG-BE-013：补齐真实业务模块、健康诊断和实验生命周期 API

- 日期：2026-12-21
- 来源：用户确认设计方案后开始本轮优化；本机 MySQL 密码已配置，允许将缺少组件安装到 D 盘根目录。
- 新增 Java 业务服务：
  - `VerificationCodeService`：Redis 使用 `ntb:v2:verify:{scene}:{userId}` + TTL；MySQL 写入 `tb_verification_code`，校验成功后 Redis 删除 Key、MySQL 写入 `used_at`；接口返回 `demoCode` 只用于本机课堂演示，明文不写入存储；
  - `RateLimitService`：Redis 使用原子计数器和窗口 TTL；MySQL 使用 `tb_rate_limit_event` 的固定窗口 upsert，并记录 blocked 次数；
  - `AuditService`：现场 API 写入 `tb_login_audit`；旧 `/token/*` 正式压测路径不调用审计旁路，避免改变 benchmark 变量；
  - `HealthService`：分别检查 Java、MySQL、Redis、7 张正式表、结果目录和 runner 文件，提供可定位的状态、耗时和错误信息。
- 新增接口：
  - `/api/auth/session/create|verify|revoke`；
  - `/api/auth/verification/send|verify`；
  - `/api/auth/rate-limit/check`；
  - `/api/health/summary`、`/api/health/details`、`/api/health/ready`；
  - `/api/explorer/overview`、`/api/explorer/mysql`、`/api/explorer/redis`；Redis Explorer 严格限制在 `ntb:v2:*`，不返回业务值；
  - `/api/experiments`、`/{runId}`、`/{runId}/results`、`/{runId}/raw`、`/{runId}/cancel`。
- 可靠性修复：
  - Explorer 首次联调发现 MySQL `rows` 是保留字，已改为 `rowCount`，并同步前端字段；
  - 实验启动限制为本机同时一个 runner，配置会校验后端、操作、并发、请求数、重复次数、预热数和超时范围；
  - runner 日志、状态 JSON、配置 JSON 均按 `runId` 隔离，Java 负责进程生命周期，Python 只通过 HTTP 调用 Java，不直连数据库。

### CHG-RUN-014：新增 Python v2.1 双层结果执行器

- 日期：2026-12-21
- 新增文件：`python-loadtest/runner.py`。
- 实现口径：
  - 后端、操作、并发档位、请求数、重复次数、预热数和超时均来自 Java 实验配置；默认口径仍为 MySQL/Redis、create/verify、`[1,10,50,100,200,500]`、10,000 请求、3 次重复、5,000 个预热 Token；
  - 使用标准库 `urllib` + `ThreadPoolExecutor`，不要求再安装新的 Python 压测框架；按批次提交 future，避免大请求数一次性占满客户端内存；
  - `phase=warmup` 记录保留在 `bench_raw.csv`，但 `bench_summary.csv` 只聚合 `phase=formal`；
  - 原始层增加 `timeout_count`、`error_rate`、`token_pool_size`、`client_host`；汇总层输出 QPS 范围、中位数延迟、错误率上界、正式样本数和成功标识；
  - 每次运行生成 `bench_raw.csv`、`bench_summary.csv`、`bench_manifest.json` 以及 `runs/{runId}.config.json|status.json|log`。
- 小规模真实 runner smoke test：
  - `runId`：`run_20261221_091457_b1a440`；
  - 配置：后端 `mysql,redis`；操作 `create,verify`；并发 `[1,2]`；每档 5 请求；1 次重复；3 个预热 Token；3,000 ms 超时；
  - 结果：状态 `succeeded`，正式汇总 8 行，原始记录 10 行；这批结果仅用于链路验收，不替代默认规模正式实验。

### CHG-FE-015：把四个前端占位页接入真实接口

- 日期：2026-12-21
- 新增前端组件：
  - `LabPage.vue`：可配置后端、操作、并发、请求数、重复、预热和超时，启动/轮询/取消真实实验；
  - `ExplorerPage.vue`：显示 `tb_` 表结构、列类型、Redis Key 类型和 TTL；
  - `ConsolePage.vue`：现场创建、验签、撤销会话，并演示验证码和限流；
  - `HealthPage.vue`：展示六类本机组件检查状态和可定位路径；
  - `api.js`：统一处理 JSON 请求、HTTP 错误和 API base。
- 修改 `App.vue`：Overview 启动后轮询 `/api/bench/results` 和 `/api/health/summary`；存在结果文件时从 `PREVIEW DATA` 切换为 `LIVE DATA`，没有 Java 服务时保留预览降级，不让视觉页面空白。
- 修改 `ThroughputChart.vue`：有真实 `verify` 汇总时按实际并发档位和 QPS 重新计算 Redis/MySQL SVG 折线；没有结果时才使用视觉预览曲线。顶部状态、Overview 指标和趋势图因此会一起从预览态切换到实时态。
- 修改 `vite.config.js`：开发代理默认指向 `http://localhost:8081`，因为 8080 被另一项目占用；可用 `VITE_BACKEND_URL=http://localhost:8080 npm run dev` 覆盖。
- 验证：`npm run build` 通过；当前新前端实例可通过 `http://127.0.0.1:5175/` 访问，5174 已被其他进程占用，未强行停止无关服务。

### CHG-TEST-016：本轮完整联调结果

- 日期：2026-12-21
- Java：`mvn test` 通过，4 个测试全部通过，0 失败、0 错误；`mvn package -DskipTests` 成功生成 `java-server/target/token-bench-1.0.0.jar`。
- Python：`python -m py_compile python-loadtest/runner.py` 通过。
- 前端：`npm run build` 通过。
- 真实服务：Redis 8.10.1 监听 `6379`；Java 连接 MySQL 成功并监听 `8081`；健康接口返回 `UP`，Java/MySQL/Redis/schema/resultDirectory/runner 均为 `UP`。
- 双后端业务 smoke：MySQL 与 Redis 均完成会话创建、验签、撤销后失效；两者均完成限流检查；Redis 完成验证码发送和成功消费；MySQL schema 仍保持 20 条种子用户。
- 在增加 `tb_benchmark_result` 原始记录索引后再次运行小规模 runner：`run_20261221_091827_4cc76a`，配置为 3 请求/档、1 次重复、2 个预热 Token；状态 `succeeded`，CSV 仍为 8 条 formal + 2 条 warmup，`tb_benchmark_result` 查询到 10 条该批次原始索引。
- 未执行：默认规模 72 组正式大实验（2 后端 × 2 操作 × 6 并发 × 3 重复）。原因是该实验会产生大量请求并改变本机数据库/Redis 数据量，保留给用户在前端确认参数后手动启动。
- 环境提示：测试日志仍有 JDK 24/Byte Buddy agent 路径乱码提示，但测试结果已是 4/4 通过；这不影响 Java 服务启动和本机 API 联调。

### CHG-FE-017：根据现场页面检查进行第二轮视觉精修

- 日期：2026-12-21
- 来源：用户要求美化界面、去掉句末句号和不必要的换行，并要求数据库区域增加滑块避免整页下拉；本轮先查看 5175 实际页面，再按截图逐页调整。
- 文案与标题：
  - Overview、Experiment Lab、Database Explorer、API Console、Health 的中文标题和说明统一移除句末 `。`；
  - 桌面端页面主标题改为单行显示，缩小标题占高；宽度较小时恢复自然换行，避免移动端横向溢出；
  - 删除 Sidebar 中的手工 `<br>`，状态说明缩短为 `Vue shell · v2.1 · LIVE DATA`。
- Explorer 滚动布局：
  - MySQL 表结构列表和 Redis Key 列表改为两个独立的内部滚动容器；
  - 面板高度跟随视口计算，保留固定标题区，列表内使用细滚动条和悬停高亮滑块；
  - 小屏幕下切换为自然高度并限制列表最大高度，保持可操作性。
- 层次与色彩：
  - 实验控制台右侧 `Run plan` 从大面积黑色容器改为白色信息面板，只保留顶部黑色识别带和珊瑚色强调线；
  - 保留 Overview 右侧小尺寸黑色指标卡作为视觉锚点，没有继续扩大黑色面积；
  - 统一页面顶部留白、标题下间距和说明文字宽度，减少首屏空白与内容跳动。
- 检查结果：
  - 已在 `http://127.0.0.1:5175/` 实际查看 Overview、Experiment Lab、Database Explorer、API Console 和 Health 页面；
  - Explorer 截图确认 MySQL 和 Redis 两列均出现独立滚动条，页面不再需要连续向下拖动查看所有数据；
  - `npm run build` 通过；本轮只修改前端文案和样式，不改 Java、MySQL、Redis 或压测结果。

### CHG-GIT-018：建立远程仓库基线并隔离本机凭据

- 日期：2026-12-21
- 来源：用户提供远程仓库 `https://github.com/CLH-captain/nosql-tokenbench`，要求提交当前版本作为后续联调前的保存点。
- 仓库定位：`tokenbench-nosql-performance-lab`，项目名保持 `TokenBench v2.1`。
- 新增 `.gitignore`，排除 Maven 构建产物、前端依赖和 dist、Python 缓存、IDE 文件、本机运行日志、压测生成结果以及本机配置文件。
- 新增 `java-server/config/application-local.example.yml`，只提供 MySQL/Redis 配置字段模板；真实的 `application-local.yml` 不进入仓库。
- README 增加中英文项目简介，并说明如何从模板生成本机配置文件。
- 本次提交范围：当前 v2.1 源码、数据库 schema/seed、实验设计、前端页面、压测执行器和升级日志；不包含 MySQL 密码、Redis 本机配置、`target/`、`node_modules/` 或本地压测产物。
- 目的：为后续真实联调和正式压测建立可回退、可审查的 Git 基线，避免将本机环境差异和凭据带入团队仓库。

### CHG-INT-019：完成第一轮真实联调与小规模实验验收

- 日期：2026-12-21
- 来源：Git 基线建立后进入真实联调阶段；本轮只验证链路，不启动默认规模的 72 组正式大实验。
- 启动环境：Redis 监听 `6379`；本项目 Java 服务监听 `8081`；Vite 前端监听 `5175`；已有其他项目占用的 `8080` 未停止或修改。
- 健康诊断：`/api/health/summary`、`/api/health/details` 和 `/api/health/ready` 均返回 `UP`；Java、MySQL、Redis、7 张正式表、结果目录和 Python runner 全部通过检查。
- 实验配置：后端 `mysql,redis`；操作 `create,verify`；并发 `[1,2]`；每档 3 个正式请求；1 次重复；2 个预热 Token；超时 3000 ms；`excludeWarmup=true`。
- 实验批次：`run_20261221_151600_55d98d`。
- 结果：
  - runner 状态 `succeeded`，退出码 0；
  - `bench_raw.csv` 产生 10 条数据，其中 2 条 warmup、8 条 formal；
  - `bench_summary.csv` 产生 8 条正式汇总；
  - MySQL 精确查询确认 `tb_benchmark_run` 写入本批次 1 条，`tb_benchmark_result` 写入本批次 10 条；
  - create/verify 的 MySQL 和 Redis 组合全部成功，错误率均为 0；
  - Redis Key 和会话数据能够在实验后通过 Explorer 读取。
- 诊断结论：Explorer 的表格行数使用 `information_schema.tables.table_rows`，InnoDB 小表可能显示估算值 0；判断实验索引是否落库必须使用精确 `COUNT(*)`，不能只看 Explorer 的 `rowCount`。
- 目的：证明前端实验参数契约、Java 生命周期管理、Python runner、双后端业务 API、raw/summary 结果文件和 MySQL 结果索引已经完成一条真实闭环；正式大规模实验仍需单独确认后执行。

### CHG-BE-020：修正 MySQL Explorer 行数显示为精确统计

- 日期：2026-12-21
- 发现：第一轮联调中 Explorer 使用 `information_schema.tables.table_rows` 展示行数；该字段对 InnoDB 小表是估算值，导致实际有数据的 `tb_benchmark_run` 和 `tb_benchmark_result` 可能显示为 `0 rows`。
- 修改文件：`java-server/src/main/java/com/example/tokenbench/controller/ExplorerController.java`。
- 修改内容：
  - 保留 `information_schema` 用于读取 `tb_` 表名和表注释；
  - 对每张受限的 `tb_` 表执行 `SELECT COUNT(*)`；
  - 将精确结果写入现有 `rowCount` 字段，保持前端接口契约不变；
  - 对动态表名进行反引号标识符转义，避免拼接 SQL 时破坏边界。
- 验证结果：Java `mvn test` 4/4 通过；服务重打包并重启后 `/api/health/ready` 返回 `UP`；`/api/explorer/mysql` 已显示 `tb_benchmark_run=3`、`tb_benchmark_result=20`、`tb_user_account=20` 等精确行数。
- 目的：让数据库 Explorer 的展示结果可以直接用于现场讲解和数据库部分验收，不再依赖 InnoDB 的估算值。

### CHG-BE-021：修正压测 backend 路由契约并改进 runner HTTP 连接

- 日期：2026-12-21
- 触发原因：第一次准备较大规模压测时发现，`TokenController` 从 URL query parameter 读取 `backend`，但旧 runner 把 `backend` 放在 JSON body 中。这样虽然结果文件写着 `mysql` 和 `redis`，实际请求可能落到默认 Redis，不能作为对比依据。
- 诊断证据：修复前 MySQL `tb_login_session` 只有极少量新行，而 Redis `ntb:v2:*` Key 持续增长；两边的存储落点与报告标签不一致。
- 修改文件：`python-loadtest/runner.py`。
- 修改内容：
  - create 请求改为 `/token/create?backend=...&userId=...&device=...`，请求体为空；
  - verify 请求改为 `/token/verify?backend=...`，请求体只保留 `token`；
  - 增加线程级 HTTP 连接复用，按线程保存 `HTTPConnection`/`HTTPSConnection`，避免每次请求重新创建 TCP 连接；
  - 连接异常时主动关闭当前连接并让当前请求计入错误统计，不把异常吞成成功；
  - 保留原有错误率、超时数和 raw/summary 产物口径。
- 验证结果：清理失效批次后重新执行，最终 MySQL `tb_login_session=25,000`，Redis `ntb:v2:*` Key 为 `25,020`；raw 中 backend 分布、MySQL 精确行数和 Redis Key 数量一致，证明两个 backend 实际分流。
- 影响边界：只修正压测客户端与 Java Controller 的接口契约，不改变 Token 安全校验顺序和业务 API 设计。

### CHG-BE-022：验证并回退 Redis pipeline 尝试，记录本机持久化干扰

- 日期：2026-12-21
- 尝试目的：希望把 Redis 会话保存过程中的 SET、ZADD、EXPIRE 合并为 pipeline，降低高并发 create 的命令往返开销。
- 实验结果：在当前 Spring Data Redis 和 Windows 本机条件下，`executePipelined` 的连接行为在高并发时产生大量 `RedisConnectionFailureException`，底层出现 `BindException: Address already in use`。该实现不能作为稳定正式方案。
- 回退决定：已恢复 `RedisTokenStore` 原本的共享 `StringRedisTemplate` 路径，继续使用现有 SET、ZADD 和 EXPIRE 逻辑；失败 pipeline 代码没有进入最终正式批次，也没有把失败结果写入报告。
- 额外观察：Redis 自动 RDB 快照在本机大批量写入期间会和压测产生磁盘竞争。正式批次开始前仅通过运行时 `CONFIG SET` 暂时关闭快照，结束后恢复为 `3600 1 300 100 60 10000`；没有修改项目默认 Redis 配置。
- 目的：优先保证结果可复现和服务稳定，避免为了追求单项性能而引入新的连接风暴或改变持久化语义。

### CHG-TEST-023：完成缩小规模正式双后端压测

- 日期：2026-12-21
- 用户约束：用户明确要求如果数据量太大可以缩小，只要能清楚对比 MySQL 和 Redis 的差异。本次因此采用能在本机稳定完成且能覆盖并发拐点的规模。
- 正式配置：
  - backend：`mysql,redis`；
  - operation：`create,verify`；
  - concurrency：`[1,10,50,100,200,500]`；
  - 每档正式请求：`2,000`；
  - repetitions：`2`；
  - warmupTokens：`1,000`/后端；
  - `excludeWarmup=true`；
  - 客户端超时：`10,000 ms`。
- 批次：`run_20261221_163515_3d5b15`，状态 `succeeded`，退出码 `0`。
- 结果文件：`bench_raw.csv` 共 `50` 行，其中 `48` formal + `2` warmup；`bench_summary.csv` 共 `24` 行；manifest 的 `errors=[]`。
- 结果索引：当前批次 `tb_benchmark_run=1`，`tb_benchmark_result=50`；MySQL `tb_login_session=25,000`；Redis `ntb:v2:*` Key `25,020`。
- 质量结果：所有正式组合错误率 `0`，超时数 `0`；没有删除或挑选单条异常记录来美化结果。
- 对比结论：
  - create 在并发 1 和 10 时 Redis QPS 分别为 MySQL 的 `1.652` 倍和 `1.301` 倍；
  - create 在 50 至 500 并发时本机 MySQL QPS 略高，Redis/MySQL 比值为 `0.899` 至 `0.926`；
  - verify 在并发 1 时 Redis 略高，10 至 500 并发两者接近且本机 MySQL QPS 略高；
  - 结果说明当前比较可以展示 Redis 的低并发 KV 优势，也诚实保留同机 Java 链路下优势不稳定的边界。
- 详细数值见：`docs/FORMAL_BENCHMARK_REPORT.md`；字段口径见：`docs/RESULT_DATA_DICTIONARY.md`。

### CHG-DOC-024：补齐结果审计、冒烟报告和本机演示手册

- 日期：2026-12-21
- 新增文件：
  - `docs/FORMAL_BENCHMARK_REPORT.md`：记录最终 runId、环境、参数、raw/summary 审计、24 组正式指标、QPS 比值和解读边界；
  - `docs/RESULT_DATA_DICTIONARY.md`：定义 raw、summary、manifest、MySQL 结果索引字段以及 warmup 排除规则；
  - `docs/SMOKE_TEST_REPORT.md`：记录健康检查、双后端业务验证、路由问题发现与最终交叉核对；
  - `docs/DEMO_RUNBOOK.md`：记录 Redis、Java、前端启动、健康检查、前端演示、正式实验和安全停止流程。
- 修改文件：`README.md`、`docs/EXPERIMENT_DESIGN.md`。
- 具体变化：
  - README 增加四份报告链接，并把默认实验说明改为当前缩小规模参数；
  - 实验设计把 summary 的重复次数改为按实际配置汇总，不再把三次重复写死；
  - 结果文件、后端路由、预热排除、精确行数和本机限制都有单独可引用的文字说明。
- 目的：让另一位开发者能够理解本轮具体改动、复现实验并解释结果，而不是只看到一组没有上下文的 QPS 数字。

### CHG-UI-025：修正真实吞吐图尺度并将 Run Plan 柔化为灰色数据卡

- 日期：2026-12-21
- 来源：用户现场检查发现 Experiment Lab 右侧 Run Plan 仍有突兀的深色带；Overview 的 Redis/MySQL 吞吐曲线重合，且用户指出两个终点应当不同。
- 视觉修改文件：`frontend/src/style.css`。
- Run Plan 修改：
  - 右侧“一场完整的对比实验”整体改为浅灰绿色数据卡；
  - 黑色整条顶部带改为浅灰识别带，只保留珊瑚色细线作为状态锚点；
  - 保留细网格、边框和偏移阴影，继续维持 Hermes-inspired 工程台风格，但降低黑白冲击。
- 图表问题定位：这不是用户判断失误。旧版 `ThroughputChart.vue` 对 Redis 和 MySQL 每条曲线分别计算 min/max 并独立拉伸到同一高度，因此即使真实 QPS 不同，也会被绘制成近似形状；两个终点圆点还使用了写死的 `cy` 坐标，没有读取真实末点。
- 图表修复文件：`frontend/src/components/ThroughputChart.vue`。
- 修复内容：
  - Redis 与 MySQL 共用同一个数据域和 y 轴尺度；
  - 真实 `verify` summary 按并发档位生成两条数据序列；
  - 末端圆点根据各自最后一个 QPS 动态计算，不再写死；
  - 预览态也改为两套有差异的示例序列，不再用两条高度近似的占位曲线。
- 同步纠正：`OverviewPage.vue` 不再写死“Redis 高于 MySQL”和“P99 降低 72.6%”，而是根据真实 QPS/P99 计算胜者、差异和正负方向。
- 验证：最终报告中的 verify 数据会在共享尺度上保留不同终点；前端 `npm run build` 通过。

### CHG-LOG-026：新增项目操作日志消息中心与日期筛选

- 日期：2026-12-21
- 来源：用户要求右上角按钮不再打开升级日志，而是查看用户对系统做过的有意义操作，并以从右侧滑出的消息中心展示最近记录和指定日期记录。
- 设计边界：
  - 记录 API Console 的创建会话、验签后查询、撤销会话、验证码、限流等业务演示动作；
  - 记录对比实验的启动、完成、失败和取消；
  - 不记录页面模块切换、打开日志、刷新 Explorer 等细粒度导航动作。
- 后端新增：`java-server/src/main/java/com/example/tokenbench/controller/ActivityController.java`。
- 后端修改：`AuditService` 增加系统操作记录入口；`ExperimentController` 记录实验启动；`ExperimentService` 在 runner 完成/失败/取消时记录结果。
- 数据复用：继续使用现有 `tb_login_audit`，不新建重复日志表；系统级操作使用 `backend=system`，业务动作继续保留 MySQL/Redis backend 标签。
- 新接口：
  - `GET /api/activity`：按时间倒序返回最近 50 条操作；
  - `GET /api/activity?date=YYYY-MM-DD`：返回指定自然日的操作。
- 前端新增：`frontend/src/components/ActivityDrawer.vue`。
- 前端修改：`App.vue`、`AppShell.vue`、`style.css`。
- 交互变化：
  - 顶部“查看变更日志”改为“操作日志”；
  - 点击后从右侧滑出消息中心抽屉，带遮罩、关闭按钮和 ESC 关闭；
  - 默认显示最近发生的操作，日期控件支持切换到当天记录；
  - 每条消息展示时间、动作、backend、结果状态和易读摘要。
- 验证结果：`/api/activity?limit=10` 返回真实业务记录；`/api/activity?date=2026-12-21` 返回指定日期记录；Java 单测 4/4 通过；前端构建通过；健康检查保持 `UP`。

### CHG-UI-027：接入正式基线并增加多维对比图表

- 日期：2026-12-21
- 来源：用户要求总览不要只展示一张读取吞吐图，并要求实验控制台在完成一场对比实验后给出更直观的 MySQL/Redis 能力对比；同时要求确认当前 MySQL 高于 Redis 的结果是否真实，而不是用预期强行修正。
- 真实数据来源：最终缩小规模正式批次 `run_20261221_163515_3d5b15` 的 `bench_summary.csv`，共 24 条正式汇总，覆盖 `create`、`verify` 两个业务操作、MySQL/Redis 两个后端和 1、10、50、100、200、500 六档并发。
- 修改文件：
  - `frontend/src/data/previewData.js`；
  - `frontend/src/App.vue`；
  - `frontend/src/components/OverviewPage.vue`；
  - `frontend/src/components/ComparisonCharts.vue`；
  - `frontend/src/components/LabPage.vue`；
  - `frontend/src/style.css`；
  - `README.md`、`docs/DEMO_RUNBOOK.md`、`docs/EXPERIMENT_DESIGN.md`。
- 总览基线：
  - 删除原先会随机变化的视觉预览指标，不再通过定时器伪造 QPS 或 P99；
  - 服务没有最新结果时，页面使用上述正式批次的 24 条真实 summary 作为 `TESTED BASELINE`，并明确显示批次号和“来自已完成正式压测”；
  - Java 服务有最新结果时，页面自动切换到最新正式结果，并以最高 verify 并发档位计算总览 KPI；
  - `ThroughputChart` 和新增图表共用实际数据，不再把预览数据和正式实验结果混在同一个口径里。
- 新增三类图表：
  1. `P99 尾延迟趋势`：按并发档位绘制 Redis 和 MySQL 的 P99，使用同一 y 轴尺度，越低越好；
  2. `QPS 倍率`：按并发档位展示 `Redis QPS / MySQL QPS`，1.00 倍为同速参考线，大于 1 才表示 Redis 吞吐更高；
  3. `业务场景对比`：在选择的并发档位同时比较 `创建会话` 与 `验签后查询` 的 Redis/MySQL QPS，避免只看 verify 单一场景。
- 实验控制台：实验状态变为 `succeeded` 后调用 `GET /api/experiments/{runId}/results`，在当前页面追加这场实验自己的三类图表；实验重新启动时清空上一场结果，避免把不同批次的数据误认为同一场实验。
- 视觉处理：新增图表沿用当前 Hermes-inspired 网格、细边框、珊瑚红/蓝色双后端标识和轻量动效；在窄屏下改为单列布局，减少横向拥挤。
- 结果解释：本批次 verify 在并发 1 时 Redis QPS `1195.867` 高于 MySQL `1182.804`；并发 10 至 500 时 MySQL QPS 约高于 Redis `4%` 至 `8%`。create 在并发 1 和 10 时 Redis 分别约为 MySQL 的 `1.652` 倍和 `1.301` 倍，50 至 500 时本机 MySQL 略高。这个结果与原始 summary 一致，不是曲线绘制错误。
- 原因边界：本项目测量的是 `HTTP → Spring Boot → HMAC-SHA256/Token 处理 → 存储查询 → 返回` 的完整业务链路，不是把 Redis 命令和 MySQL SQL 单独放在同一个基准程序中比较。两者在同一台机器上运行时，MySQL 的连接池、索引、Buffer Pool 和本机缓存可能抵消 SQL 的一部分开销；Redis 还可能受到 Java 调度、网络往返、多个命令写入和 Windows 磁盘持久化竞争影响。因此不能把“Redis 通常适合高并发”改写成“任何场景 Redis 必然更快”。
- 适用场景说明：Redis 更容易领先于独立数据库服务、数据完全在内存、请求是简单 `GET/SET/MGET`、大量并发客户端、TTL/计数器/限流等原子 KV 操作，以及使用批量/流水线减少往返的场景；MySQL 可能领先或接近的条件包括同机运行、单点索引查询、Buffer Pool 命中、共享 Java/HTTP/CPU 链路和 Redis 每次业务动作包含多条命令。
- 验证：`npm run build` 通过；`git diff --check` 无错误；Java `mvn test` 4/4 通过；`/api/health/ready` 返回 `UP`；`/api/experiments/run_20261221_163515_3d5b15/results` 返回 24 条、覆盖 `create,verify` 和 `mysql,redis` 的正式汇总。

### CHG-UI-028：放大前端紧凑字体并修正 Hero 标题换行

- 日期：2026-12-21
- 来源：用户现场检查发现导航辅助文字、统计口径、图表说明和实验配置标签偏小；总览 Hero 动态标题“`MySQL 在当前读取链路上更快`”在桌面宽度下出现末字单独换行，破坏信息层次。
- 修改文件：`frontend/src/style.css`。
- 字体调整：
  - 将导航辅助文字、顶部状态、实验标签、图表说明、表单标签、结果元数据和操作日志中的紧凑字号整体提高约 `1px`；
  - 将导航名称、实验名称、面板说明和部分结果文本提高到更适合现场投影和浏览器查看的字号；
  - 保留主标题、指标数字和黑色实验舞台的原有层级，避免所有文字无差别放大。
- 布局防挤兑：
  - 桌面宽度下 Hero 标题取消不必要的最大宽度限制，并保持标题整句不换行，避免“快”字单独掉到下一行；
  - 在 `980px` 及以下恢复标题自然换行，保证窄屏不会横向溢出；
  - 现有导航隐藏、单列卡片和表单响应式规则保持不变，放大字号后不强行压缩组件。
- 范围边界：本条只调整可读性和布局，不修改压测请求、统计口径、数据库结构或 Redis/MySQL 结果。
- 验证：`npm run build` 通过；前端开发地址 `http://127.0.0.1:5175/` 返回 `200`。

### CHG-BENCH-029：将最终压测收敛为统一登录认证阶段实验

- 日期：2026-12-22
- 来源：用户确认不再保留“完整认证链路基线”和“Token 热路径认证”两套展示方式，要求在现有登录认证业务中拆分阶段，对比出 Redis 在真实高频环节的优势；验证码内容固定在本地测试池中，整套系统一次完成。
- 设计结论：本轮不再追加新的实验模式，也不保留旧版 `create`/`verify` 正式基线。一次实验固定覆盖 `verify`、`rate_limit`、`code_verify` 三个阶段；会话创建只做预热，不进入正式统计。

#### 1. 后端阶段接口

- 新增 `java-server/src/main/java/com/example/tokenbench/controller/BenchmarkController.java`，提供正式 runner 使用的三个接口组：
  - `POST /api/benchmark/rate-limit/check`：调用固定窗口限流服务；
  - `POST /api/benchmark/verification/prepare`：准备固定验证码 scene 池、使用状态和 TTL；
  - `POST /api/benchmark/verification/verify`：执行验证码 hash 比较和一次性消费。
- benchmark 阶段接口刻意不写入逐请求审计日志。原因是逐请求审计会把额外 MySQL 写入混进被测路径，改变 Redis/MySQL 的比较对象；用户手动演示和实验生命周期仍通过项目操作日志记录。
- `RateLimitService` 的两条存储路径保持业务语义一致：Redis 使用 `INCR`，首次计数设置 `EXPIRE`；MySQL 使用 `INSERT ... ON DUPLICATE KEY UPDATE` 后查询窗口计数。
- `VerificationCodeService` 新增 `prepareBenchmarkCodes(...)`：
  - 默认固定测试码为 `123456`，只保存 SHA-256 hash；
  - 每次正式重复前删除/清理当前前缀的旧记录，重新设置同一 hash 和新的 TTL；
  - Redis 重新写入带 TTL 的 String Key；MySQL 批量插入带 `expires_at` 的记录；
  - 不在正式请求内生成随机验证码，避免把生成成本混进对比。

#### 2. runner 统计口径

- `python-loadtest/runner.py` 新增三个正式 operation 的请求构造：
  - `verify`：`/token/verify?backend=...`，从预热 Token 池取 Token；
  - `rate_limit`：调用 benchmark 限流接口，为每组组合使用独立逻辑 key；
  - `code_verify`：先准备固定验证码池，再使用唯一 scene 逐个消费验证码。
- runner 默认 operation 从旧的 `create,verify` 改为 `verify,rate_limit,code_verify`；保留 `create` 分支只用于兼容旧配置和 Token 预热。
- 每个后端默认预热 `5,000` 个 Token，预热真实调用 `/token/create`，但只写入 `phase=warmup` 的 raw 行；summary 只接收 formal 行。
- 默认并发从 `[1,10,50,100,200,500]` 收敛为 `[10,50,100,200,400,600]`，每档 `2,000` 请求，重复 `2` 次，客户端超时 `10,000 ms`。
- manifest 增加 `verificationFixtureUserId`、`verificationFixtureCode` 和 `verificationFixtureTtlSeconds`，让固定验证码池可审计、可复现。

#### 3. 最终正式批次

- runId：`run_20261222_105632_cf3a91`；执行时间：`2026-12-22 10:56:32` 至 `10:57:47`，UTC+8。
- 配置：MySQL + Redis；阶段 `verify,rate_limit,code_verify`；并发 `10,50,100,200,400,600`；每档每次 `2,000` 请求；重复 `2` 次；每后端预热 `5,000` Token；固定验证码用户 `10001`、内容 `123456`、TTL `300` 秒。
- 统计量：`144,000` 条正式 HTTP 请求；`10,000` 条预热请求；`bench_raw.csv` 74 行，其中 72 条 formal + 2 条 warmup；`bench_summary.csv` 36 行。
- 结果：manifest `status=succeeded`，`errors=[]`；36 个正式组合错误率均为 0；`tb_benchmark_result` 与 raw 行数一致。
- 结果摘要：
  - `rate_limit`：Redis 六档全部领先，QPS 为 MySQL 的约 `4.69～6.16` 倍；并发 600 为 Redis `4022.994`、MySQL `816.261`，P99 为 `33.158 ms` 对 `1856.134 ms`；
  - `code_verify`：Redis 六档全部领先；并发 600 为 Redis `4039.048`、MySQL `3543.104`；
  - `verify`：Redis 六档中的五档领先；并发 400 MySQL `3409.209`、Redis `3282.485`，保留为真实小幅反转点。
- 解释：限流和验证码属于 Redis 擅长的原子计数、TTL、内存 Key 和短生命周期数据；完整 verify 仍包含 HMAC、hash、HTTP、Java 调度和后端查询，因此存储差异会被共同成本摊平，不能把 Redis 描述为任何环境都必然更快。

#### 4. 前端结果口径

- `frontend/src/App.vue` 只接受 `verify`、`rate_limit`、`code_verify` 三个正式阶段；旧的 create-only 或无支持阶段的结果会被忽略。
- 总览 KPI 默认聚焦 `rate_limit` 的最高并发档位，并根据真实 summary 动态计算 QPS 胜者、P99 胜者、倍率和错误率；不再写死 MySQL/Redis 的胜负文案。
- `OverviewPage.vue`、`ThroughputChart.vue`、`ComparisonCharts.vue` 改为统一登录认证阶段文案；无正式结果时显示 READY 空状态，不调用旧批次或随机预览曲线；有结果时显示 LIVE DATA。
- 业务场景图表现在支持 Token 验证、登录限流、验证码校验；QPS 倍率低于 `1.00` 时保留 MySQL 领先的真实结果，避免通过视觉缩放掩盖差异。
- `LabPage.vue` 默认勾选三个阶段，明确说明会话创建只做预热、验证码固定池每轮重置且不把准备动作计入正式统计。
- `previewData.js` 同步清理旧 create/verify 和“待接入真实 API”文案；`baselineRows` 置空，避免旧批次继续充当当前基线；页面配置卡片改为最终阶段和默认参数。

#### 5. 文档和验证

- 重写 `docs/EXPERIMENT_DESIGN.md`：明确统一实验范围、三阶段接口、固定验证码池、warmup/formal 规则、指标定义、前端展示和结果边界。
- 重写 `docs/FORMAL_BENCHMARK_REPORT.md`：记录最终 runId、环境、144,000 条正式请求、36 条 summary、三阶段完整 QPS/P99 表格和 Redis/MySQL 差异解释。
- 更新 `docs/RESULT_DATA_DICTIONARY.md`：补充正式 operation 枚举、固定验证码 manifest 字段、benchmark 接口和 36 条 summary 行数检查规则。
- 更新 `docs/DEMO_RUNBOOK.md`：现场默认操作改为三个认证阶段，并补充 READY/LIVE DATA、固定验证码和图表讲解顺序。
- 更新 `README.md`：统一入口、默认参数、正式阶段和结果解释不再引用旧 create 正式基线。
- 已验证：`npm run build` 通过；`python -m py_compile runner.py` 通过；Java `mvn test` 4/4 通过；`/api/health/ready` 返回 `UP`；`/api/bench/results` 返回 36 条正式 summary；前端 `http://127.0.0.1:5175/` 返回 HTTP 200。

### CHG-UI-030：完成界面信息架构、图表可解释性与实验稳定性收口

- 日期：2026-12-22
- 来源：用户现场查看页面后提出 7 类具体问题：Overview 重复标题、最近实验错位、吞吐图缺少坐标说明、实验控制台失败、Redis Key 列表缺少分块、健康诊断卡片不等宽、`LIVE FEED` 红色状态语义不清；同时要求本轮完成后主动检查系统并写清额外优化。
- 本轮性质：正式前端和实验执行器收口，不改变课程大作业已经确定的三阶段业务模型、数据库名称、Redis 前缀和正式统计口径。

#### 1. Overview 信息架构调整

- 修改文件：`frontend/src/components/OverviewPage.vue`、`frontend/src/App.vue`、`frontend/src/data/previewData.js`、`frontend/src/style.css`。
- 删除 Hero 内部重复的动态胜负大标题，不再同时展示“登录认证性能实验台”和“Redis 在登录限流阶段更快”两套主标题。
- 主标题统一为“登录认证性能实验台”；Hero 内部改为“当前聚焦阶段 + 并发档位 + 统一认证链路说明”，动态胜负只保留在倍率卡和指标卡中，避免标题层级互相争夺。
- 将原来的“吞吐图 + 最近实验”双栏关系调整为纵向层次：
  1. 最近实验独占一行；
  2. 认证阶段吞吐趋势独占下一行；
  3. 认证阶段性能分解继续位于其后。
- 最近实验增加 `RUN ID`、阶段集合、并发档位、正式请求数、重复次数和统计口径字段，并把 ID、实验描述、事实字段和状态拆成独立网格列，修正原截图中的文字交叠和右侧状态错位。
- 右侧 Run Plan 改为灰绿色数据卡，新增实验说明、并发档位、单档请求数、正式重复、预热策略和结果产物说明，避免大面积留白只显示几行字段。

#### 2. 图表补全坐标、单位和解释口径

- 修改文件：`frontend/src/components/ThroughputChart.vue`、`frontend/src/components/ComparisonCharts.vue`、`frontend/src/style.css`。
- `认证阶段吞吐趋势` 增加真实共享 y 轴刻度、x 轴并发 worker 标签、QPS 单位、成功请求/秒解释以及 `formal 样本中位数` 统计口径。
- `P99 尾延迟趋势` 增加独立 y 轴刻度和 `ms` 单位，曲线使用 Redis/MySQL 共享尺度；补充“数值越低越优”和 formal median 说明。
- `吞吐倍率` 增加 `0×`、`1.00× 同速基准` 和最大倍率刻度，明确横向长度含义，避免只看到一排红条却不知道比较基准。
- `认证业务场景对比` 增加纵轴、横轴和成功请求/秒说明，明确柱高是按本组最大观测值归一化，防止不同业务阶段的柱高被误读为原始 QPS 等比例。
- 将“把登录认证拆成可解释的阶段”等偏口语表达改为“认证阶段性能分解”“在统一请求口径下比较……吞吐及 P99 尾延迟”等更适合课程报告和答辩的表述；同时收紧 Lab、Explorer、API Console、Health 的说明文案。

#### 3. 修复实验失败的 Windows 文件竞争

- 修改文件：`python-loadtest/runner.py`。
- 失败现象：`run_20261222_131941_bf2416` 在 Java 轮询状态文件时出现 `WinError 5 拒绝访问`，失败点是 Python 临时 JSON 文件替换为 `*.status.json` 的瞬间竞争。
- 修复方式：`write_json()` 在写完临时文件后执行目标替换；捕获 `PermissionError` 后最多重试 12 次，每次按 `0.08s × (attempt + 1)` 退避；无论成功或失败都清理临时文件。
- 设计边界：没有关闭 Java 轮询，也没有放弃原子写入；仍然保证状态文件不会被半截 JSON 读取，只对 Windows 文件句柄释放的短暂竞争做可控重试。
- 真实回归：通过 `POST /api/experiments` 启动小规模批次 `run_20261222_134137_7fd23f`，配置为 MySQL + Redis、`rate_limit`、并发 10、每后端 30 次正式请求、1 次重复、4 个预热 Token。最终 `status=succeeded`、`exitCode=0`、4 条 raw 行、2 条 summary 行，没有再次出现 `WinError 5`。
- 回归后的 `bench_raw.csv`、`bench_summary.csv`、`bench_manifest.json` 已恢复为正式批次的 36 条 summary 结果，避免小规模验证数据替换总览展示；MySQL 中保留该回归批次的实验索引和审计记录，作为本轮稳定性验证的可追溯记录。

#### 4. Explorer、Health 和顶部状态语义优化

- 修改文件：`frontend/src/components/ExplorerPage.vue`、`frontend/src/components/HealthPage.vue`、`frontend/src/components/AppShell.vue`、`frontend/src/style.css`。
- Redis Key 从连续裸行改为和 MySQL 表结构一致的独立卡片：每个 Key 单独显示 `KEY` 标识、截断后的 Key 名、TTL、业务类别、Redis 类型和 TTL 是否启用；保留内部滚动条，避免页面无限向下拉伸。
- 健康诊断六个组件统一使用 `repeat(3, minmax(0, 1fr))` 和等高网格；移除底部“工作目录 / 结果文件”两行；`resultDirectory` 和 `runner` 卡片不再展示绝对路径，改为“结果目录可写”和“runner.py 可执行”等语义状态。
- `LIVE FEED` 之前使用 Redis 珊瑚红作为装饰色，红点本身不代表错误，但容易被理解为告警。本轮改为 `LIVE RESULT`，真实数据状态使用绿色活动点；离线/预览状态使用灰色点和 `UI PREVIEW`，错误状态继续由明确的 `danger` 状态样式表达。

#### 5. API Console 与消息中心现场核验

- 在当前本机页面真实执行 Redis “创建会话”：返回 `200 / JSON`、backend=`redis`、TTL=`7200s`，会话 Token 自动回填。
- 继续执行“验签后查询”：返回 `valid=true`、用户 ID=`10001`、`lookupMs=0.97ms`，说明 API Console 的左侧业务动作和右侧响应卡片状态联动正确。
- 打开顶部“操作日志”后，右侧抽屉正确显示最近操作、日期控件和按时间倒序的消息列表；当前可见“创建会话”“验签后查询”“启动对比实验”“完成对比实验”等记录，没有把模块切换记录成噪声。
- 该现场验证会在 `tb_login_audit` 和 Redis 中留下真实演示会话及操作记录，符合系统“真实 API 演示 + 操作审计”的设计，不伪造响应文本。

#### 6. 主动自查发现并修正的额外问题

- 视觉检查中发现 P99 图表的数据路径已经存在，但 `.tb-mini-line-chart` 在 flex 容器中没有 `flex: 1`，实际 SVG 宽度被压成约 `1.33px`，因此曲线肉眼不可见。增加 `min-width: 0; flex: 1 1 auto` 后，实际 SVG 宽度恢复为约 `467.7px`，Redis/MySQL 两条尾延迟曲线均可见。
- 该问题不属于用户截图中直接指出的文案或颜色问题，但会直接影响图表可信度，因此作为本轮自查项一并修复并记录。

#### 7. 验证清单

- `npm.cmd run build`：通过，Vite 21 个模块转换成功。
- `git diff --check`：通过，无空白错误。
- `GET http://127.0.0.1:8081/api/health/ready`：HTTP 200，状态 `UP`。
- `GET http://127.0.0.1:5175/`：HTTP 200。
- `GET /api/bench/results`：恢复后仍为 `source=summary`、36 条正式汇总。
- 浏览器视觉检查：Overview、Experiment Lab、Database Explorer、API Console、Health 五个页面均已检查；吞吐趋势、P99 曲线、倍率图、场景柱状图、Run Plan、Redis Key 卡片、等宽健康卡片和消息中心抽屉均已确认可见。

#### 8. 未修改范围

- 未改变 `nosql_token_bench` 数据库名称、`tb_` 表前缀、`ntb:v2:` Redis Key 前缀、三阶段正式实验定义和 `formal / median` 统计规则。
- 未删除用户已有实验文件、MySQL 业务数据或 Redis 正式 Key；本轮只删除了由本次回归临时创建的备份目录。

### CHG-UI-031：总览批次历史、成功率语义与实验状态信息收口

- 日期：2026-12-22
- 来源：用户现场继续检查总览和实验控制台后提出 8 类调整：主标题应直接进入 Hero 大板块、删除实验批次元信息、错误率改为成功率、吞吐图删除默认说明、侧栏删除版本小字、成功实验不再显示无意义的 runner 路径占位、顶部状态去掉重复的 `LIVE RESULT`、最近实验增加日期筛选和分页。
- 本轮目标：不改变三阶段登录认证压测逻辑，只修正信息层级、结果解释和真实批次查询方式。

#### 1. 总览 Hero 重排

- 修改文件：`frontend/src/components/OverviewPage.vue`、`frontend/src/style.css`。
- 移除 Overview 原独立页头和 Hero 内部的“当前聚焦阶段 / 实验批次 / 正式样本 / 统计口径 / 状态”元信息行，避免同一页重复出现两套标题和一行用户不需要的内部字段。
- 将 `登录认证性能实验台` 与正式说明 `以统一认证入口比较 Redis 与 MySQL 在 Token 验证、登录限流和验证码校验阶段的吞吐与尾延迟` 直接放入 Hero 左侧；检查环境和新建实验按钮随主标题保留在同一信息层级。
- 为 Hero 增加 `translateY(-4px)`、阴影和边框过渡，鼠标悬浮时形成轻量浮层，不增加大面积黑色背景或影响内容阅读。
- 桌面端主标题保持单行，`980px` 以下恢复自然换行，避免放大字体后出现单字挤兑或横向溢出。

#### 2. 指标和状态语义修正

- 将总览统计卡片“错误率”改为“成功率”，成功率按正式结果的最大错误率计算 `100 - errorRate`，无正式数据时显示 `—`。
- 成功实验的状态区域不再显示 `runner 尚未写出日志路径` 和 `runner 尚未写出状态路径` 这类与成功状态不符的占位文案。
- 成功状态改为三个可复核产物卡片：`bench_raw.csv` 原始测量、`bench_summary.csv` 正式汇总和 `bench_manifest.json` 机器与口径清单，并显示 raw 行数和 summary 条数。
- 非成功状态只显示批次状态说明和批次标识，保留定位失败所需的信息但不伪造文件路径。
- 删除吞吐趋势标题下“默认聚焦登录限流 · 吞吐量单位为 QPS · 横轴为并发 worker 数”的重复小字，图表本身继续保留轴刻度、单位和统计口径。

#### 3. 实验历史改为真实数据库索引

- 修改文件：`java-server/src/main/java/com/example/tokenbench/controller/ExperimentController.java`、`java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java`、`frontend/src/App.vue`。
- 新增只读接口 `GET /api/experiments?limit=100`，直接查询 `tb_benchmark_run`，返回 `run_id`、状态、开始时间、结束时间和脱敏后的实验配置；不返回工作目录、日志文件路径等本机内部路径。
- 前端不再把最新结果硬编码成唯一一条“最近实验”，而是根据真实批次配置生成阶段、并发档位、正式请求数、重复次数、汇总条数和执行时间。
- 修正一次现场发现的覆盖问题：最新批次实际配置为 1 次重复时，不能被实时结果兼容对象中的旧默认值覆盖；现在最近实验始终以 `tb_benchmark_run.config_json` 为准。当前最新批次实际显示为 1 次重复、72,000 次正式请求、36 条汇总。
- 后端历史接口不可用时，前端才回退到已有操作日志中的启动/完成/失败/取消事件，保证页面仍能展示批次，不伪造详细配置。

#### 4. 最近实验日期筛选和分页

- 最近实验改为全宽区域，增加日期选择器；未选择日期时展示全部历史批次，选择日期后只显示该日的实验。
- 固定每页最多 3 条，当前批次不足 3 条时按实际数量适配；增加首页、上一页、下一页、末页和页码输入框，页码输入支持回车和失焦提交，并自动限制在合法页码范围内。
- 每条记录补充日期、开始/结束时间、阶段、并发、正式请求数、重复次数和状态，保留 `RUN ID` 便于和结果文件、数据库记录对应。
- Edge 现场验证：2026-12-22 筛选后显示 6 场实验、每页 3 条、共 2 页；点击下一页显示剩余 3 条；直接输入第 1 页和恢复“全部日期”均生效，全部历史共 7 场、3 页。

#### 5. 顶部和侧栏去重

- 修改文件：`frontend/src/components/AppShell.vue`。
- 删除侧栏底部 `Vue shell · v2.1 · LIVE DATA` 小字，避免把实现信息当作用户状态展示。
- 删除顶部独立黑色 `LIVE RESULT / UI PREVIEW` 胶囊，保留 `LOCAL / LIVE RESULT`、绿色 `FEED ACTIVE` 和操作日志按钮，消除截图中的重复状态。
- `FEED ACTIVE` 的绿色点表示数据流处于可用状态，不代表错误；错误状态继续使用明确的失败状态标签表达。

#### 6. 验证记录

- `npm.cmd run build`：通过，Vite 21 个模块转换成功。
- `python -m py_compile python-loadtest/runner.py`：通过。
- Java 使用 `D:\apache-maven\bin\mvn.cmd -q -Dmaven.repo.local=D:\maven-repository-tokenbench -DskipTests package`：通过；仅因为旧服务锁定 jar 重启了项目 Java 进程，Redis 和前端未停止。
- Java 使用同一 Maven 缓存执行 `mvn test`：通过，`TokenServiceTest` 2/2、`BackendTypeTest` 2/2，共 4/4。
- `GET /api/health/ready`：HTTP 200，状态 `UP`。
- `GET /api/bench/results`：`source=summary`、36 条正式汇总。
- `GET /api/experiments?limit=100`：返回 7 个真实批次；最新批次 `run_20261222_144444_32acbd` 状态 `SUCCEEDED`，配置重复次数 `1`。
- Edge 页面回归：确认主标题只出现一次、错误率文案消失、成功率出现、旧 runner 占位文案消失、顶部无独立重复胶囊、日期筛选和分页可操作；实验控制台正常加载且无前端错误提示。

#### 7. 未修改范围

- 未改变 Redis Key 前缀、MySQL 数据库和表结构、三阶段业务接口、验证码固定测试池、warmup/formal 统计规则或已有正式结果文件。
- 未将 MySQL/Redis 的性能结果人为改写为预期结论；图表仍显示当前本机真实测量，Redis 优势由限流和验证码阶段体现，Token 完整验证阶段允许保留接近或反超的真实结果。

### CHG-BENCH-032：新增 800/1000 高并发档位并完成定向压测

- 日期：2026-12-22
- 来源：用户要求继续扩大并发量，并明确本轮只需要验证 `800` 和 `1000` 两个新档位；此前的 `10、50、100、200、400、600` 档位已有正式结果，不再重复作为本轮结论。
- 本轮目标：在不改变登录认证业务链路、后端实现和统计口径的前提下，用两个更高并发档位观察 Redis 在登录限流、验证码校验和 Token 验证三个阶段的实际表现。

#### 1. 配置与代码调整

- `frontend/src/components/LabPage.vue`：实验控制台并发选项扩展为 `10、50、100、200、400、600、800、1000`，默认配置包含全部八个可选档位；用户也可以只保留 `800、1000` 后启动专项实验。
- `frontend/src/App.vue`：兼容解析和最近实验展示支持 `800、1000`，并根据实际结果动态显示本次实验的并发档位，避免继续写死为 `600`。
- `frontend/src/data/previewData.js`：预览态实验计划同步到八档并发和 `48 条阶段汇总`，保持界面预览与真实配置一致。
- `python-loadtest/runner.py`、`java-server/.../ExperimentService.java`：无配置时的后端兜底并发列表同步扩展到 `800、1000`，不改变用户显式传入的并发列表。
- `README.md`、`docs/EXPERIMENT_DESIGN.md`、`docs/DEMO_RUNBOOK.md`：补充高并发档位、适用目的和超时时可以取消非必要档位的说明。
- 未修改：三阶段接口、MySQL/Redis 路由、验证码固定测试池、预热 Token 排除规则、`formal / median` 汇总规则和结果文件的双层结构。

#### 2. 定向实验记录

- 实验批次：`run_20261222_152331_3c8a89`
- 本机环境：`Ccaptain-laptop`，Java API `http://127.0.0.1:8081`，Redis 和 MySQL 均为本机服务。
- 后端：`mysql`、`redis`。
- 阶段：`verify`、`rate_limit`、`code_verify`。
- 并发：仅 `800`、`1000`。
- 每档每次请求数：`2000`；正式重复：`2` 次；预热 Token：`5000`；预热不计入正式汇总；请求超时：`10000 ms`。
- 正式请求数：`2 后端 × 3 阶段 × 2 并发档位 × 2 重复 × 2000 = 48000` 次；另有两后端各自的预热请求。
- 运行状态：`succeeded`，耗时约 `28 秒`，无错误、无超时失败。
- 结果完整性：`bench_raw.csv` 为 `26` 行，`bench_summary.csv` 为 `12` 行，`bench_manifest.json` 记录 `errors=[]`；`12` 行汇总对应 `2 后端 × 3 阶段 × 2 并发档位`。

#### 3. 800/1000 并发结果

| 阶段 | 并发 | MySQL QPS | Redis QPS | Redis/MySQL | MySQL P99 | Redis P99 | 结论 |
|---|---:|---:|---:|---:|---:|---:|---|
| 登录限流 | 800 | 750.69 | 3214.14 | 4.28× | 1996.26 ms | 39.69 ms | Redis 明显领先 |
| 登录限流 | 1000 | 755.71 | 3241.45 | 4.29× | 1906.18 ms | 39.61 ms | Redis 明显领先 |
| 验证码校验 | 800 | 2865.45 | 3169.24 | 1.11× | 46.40 ms | 37.44 ms | Redis 小幅领先 |
| 验证码校验 | 1000 | 2920.86 | 3092.45 | 1.06× | 50.54 ms | 42.16 ms | Redis 小幅领先 |
| Token 验证 | 800 | 4253.84 | 3255.32 | 0.77× | 29.80 ms | 41.70 ms | MySQL 领先 |
| Token 验证 | 1000 | 4213.44 | 3089.07 | 0.73× | 33.53 ms | 43.84 ms | MySQL 领先 |

#### 4. 结果解释

- 800 和 1000 并发已经足以把登录限流阶段的差异拉开：Redis QPS 约为 MySQL 的 `4.28～4.29` 倍，P99 从约 `1.9～2.0 秒` 降到约 `40 ms`。这与 Redis 使用原子计数和内存 Key 操作的业务特征一致。
- 验证码校验阶段 Redis 只小幅领先，说明固定验证码读取和校验链路中仍有 HTTP、序列化、线程调度以及校验逻辑等共同成本；不能把全部耗时都归因于存储后端。
- Token 验证阶段本轮仍由 MySQL 领先，说明当前接口的签名解析/验签和本机连接池、缓冲池开销已经成为主要因素。该结果没有被人为修正，图表应继续如实呈现阶段差异。
- 因此，本轮证明的是“提高并发后 Redis 在适合 Key-Value 原子操作的阶段优势更明显”，而不是“所有认证阶段 Redis 都必然更快”。后续答辩应把登录限流作为 Redis 优势主证据，把验证码校验作为小幅优势，把 Token 验证作为完整链路中受共同计算成本影响的对照结果。

#### 5. 验证记录

- `npm.cmd run build`：通过。
- `python -m py_compile python-loadtest/runner.py`：通过。
- `git diff --check`：通过。
- `GET /api/health/ready`：HTTP 200，状态 `UP`。
- 定向批次状态接口：`succeeded`，`12 条正式汇总`。
- 定向批次结果接口：返回 `12` 行，三阶段、两后端、两个并发档位齐全。

### CHG-BENCH-033：增加 Token 验证预热、扩大 Token 池并交替调度后端

- 日期：2026-12-22
- 来源：用户要求继续验证 Token 验证阶段，增加真实验证预热、避免固定后端先后顺序，并扩大 Token 池规模。
- 本轮目标：把“Token 创建预热”与“Token 验证链路预热”分开，同时消除 MySQL 总是先执行或 Redis 总是后执行造成的运行状态偏差。

#### 1. runner 行为调整

- 修改 `python-loadtest/runner.py`，新增 `verifyWarmupRequests` 配置，默认每个后端 `5,000` 次真实 `/token/verify` 预热。
- Token 创建预热仍使用 `phase=warmup`，验证预热新增 `phase=warmup_verify`；两类记录都进入 `bench_raw.csv`，但 `summarize()` 只汇总 `phase=formal`，因此不会污染正式 QPS、P99、错误率和正式样本数。
- Token 池默认从每个后端 `5,000` 个扩大到 `50,000` 个，正式 Token 验证从更大的随机工作集取样。
- runner 先分别完成两个后端的 Token 创建和验证预热，再按“操作 + 并发档位 + 重复序号”成对执行正式请求：奇数重复按配置顺序，偶数重复反转后端顺序。
- `bench_manifest.json` 新增 `verifyWarmupRequests` 和 `backendOrder=alternating-per-repeat`，结果具备可复核的调度口径。

#### 2. Java 和前端配置调整

- `ExperimentService.normalizeConfig()` 增加 `verifyWarmupRequests`，并将默认 `warmupTokens` 改为 `50,000`；历史批次接口公开验证预热数量和后端调度策略。
- Experiment Lab 增加“验证预热请求”输入项，Run Plan 明确显示 Token 池规模、验证预热次数和“按重复交替执行”。
- README、实验设计和演示手册同步新的预热层级、交替调度规则和降级建议。

#### 3. 定向实验记录

- 实验批次：`run_20261222_155402_da66d5`
- 操作：仅 `verify`，用于隔离 Token 验证阶段的影响。
- 后端：MySQL、Redis；并发：`800、1000、1500、2000`。
- Token 池：每个后端 `50,000` 个；验证预热：每个后端 `5,000` 次。
- 正式请求：每档 `5,000` 次，`3` 次重复；正式请求总量 `120,000` 次。
- 原始记录：`28` 行，其中 `2` 行 Token 创建预热、`2` 行验证预热、`24` 行正式测量。
- 正式汇总：`8` 行；无错误、无超时失败。
- 原始文件顺序已验证为交替模式，例如同一档位的重复序列为 `mysql → redis`、`redis → mysql`、`mysql → redis`。

#### 4. 实测结果与边界

| 并发 | MySQL QPS | Redis QPS | Redis/MySQL | MySQL P99 | Redis P99 |
|---:|---:|---:|---:|---:|---:|
| 800 | 2639.16 | 2490.62 | 0.94× | 74.81 ms | 79.64 ms |
| 1000 | 2632.08 | 2626.23 | 1.00× | 72.43 ms | 79.11 ms |
| 1500 | 2452.82 | 2584.80 | 1.05× | 73.02 ms | 74.30 ms |
| 2000 | 2777.99 | 2693.61 | 0.97× | 68.42 ms | 73.08 ms |

- 这次改造证明：固定后端先后顺序和 Token 验证冷启动确实需要被控制，新的 `warmup_verify` 和交替调度已经生效。
- 但扩大到 `50,000` 个 Token 后，Redis 只在 `1500` 并发档位出现小幅领先，不能证明 Token 池大小本身可以稳定改变胜负。
- 当前 Token 验证仍由 HMAC、SHA-256、HTTP、线程调度、Redis JSON 反序列化和 MySQL 唯一索引点查共同组成；数据池扩大后 MySQL 仍能保持接近，说明后续若要稳定体现 Redis 优势，应继续拆分存储耗时或优化 Redis 会话值的反序列化路径，而不是继续盲目增加请求数。

#### 5. 验证记录

- `python -m py_compile python-loadtest/runner.py`：通过。
- `npm.cmd run build`：通过，Vite 21 个模块转换成功。
- Java Maven package：通过，新的 jar 已重新生成并启动在 `8081`。
- `/api/health/ready`：HTTP 200，Java、MySQL、Redis 均为 `UP`。
- 定向实验状态：`succeeded`，`28` 条 raw、`8` 条 summary，错误列表为空。

### CHG-AUTH-034：在完整 Token 验证链路中加入条件滑动续期

- 日期：2026-12-22
- 需求来源：用户确认继续沿用当前登录认证业务，不新增第二种展示模式；但需要在完整认证链路中真实体现 Redis 在高并发、内存 KV 和 TTL 续期场景下的优势。
- 本轮目标：让“普通验证”和“临近过期续期”共存于同一 `verify` 入口，保留 HMAC、Token hash、后端查询、撤销/过期判断等生产链路；通过真实续期写入而不是视觉占位或改写结果来观察两种后端差异。

#### 1. 为什么原来的 verify 链路不足以说明 TTL 优势

原来的 `verify` 主要是“验签后按唯一 Token hash 查询并返回”，Redis 和 MySQL 在存储层都接近一次点查。即使 Redis 数据在内存中，完整请求仍然要支付 HMAC、SHA-256、HTTP、Java 线程调度、连接池和 JSON 反序列化成本；本机 MySQL 又可能受益于唯一索引和 Buffer Pool，因此继续盲目扩大请求数或 Token 池并不能稳定改变胜负。

本轮选择真实登录会话中常见的滑动续期：活跃用户接近空闲 TTL 时延长会话，不活跃用户仍然自然过期。这样同一条认证请求有 80% 普通验证、20% 条件续期，既没有绕过安全链路，也把 Redis 的 TTL 更新能力纳入了可审计的正式工作负载。

#### 2. 具体策略和安全边界

- 空闲会话 TTL：`7200 s`；续期阈值：剩余 TTL `<=20%`，即 `1440 s`；绝对生命周期：`86400 s`；
- 正式工作负载：80% 普通验证 + 20% 临近过期续期验证；runner 固定每五个请求中的第五个使用续期池；
- 续期过期时间：`min(now + 7200 s, issuedAt + 86400 s)`，不会通过续期突破绝对生命周期；
- 无效签名、已撤销、已过期和达到绝对生命周期上限的 Token 不续期；
- 续期写入失败只记录 `RENEWAL_FAILED`，有效认证仍返回 `valid=true`，防止把存储写入失败误判为登录失败；
- Redis 使用 `SET ... XX` 只更新已有会话 Key，并刷新用户会话索引和 TTL；
- MySQL 使用 `revoked_at IS NULL` 与 `expires_at > CURRENT_TIMESTAMP(3)` 条件更新，复用 `tb_login_session.last_seen_at`，不新增业务表；
- 续期 fixture、Token 创建预热和真实验证预热均不进入正式 QPS、P99、错误率或正式样本数。

#### 3. 文件级变更清单

Java 服务：

- `java-server/src/main/java/com/example/tokenbench/store/SessionRecord.java`：增加可空 `lastSeenAt`，兼容旧 Redis JSON；
- `java-server/src/main/java/com/example/tokenbench/store/TokenStore.java`：增加 `renew(...)` 条件写入契约；
- `java-server/src/main/java/com/example/tokenbench/service/TokenService.java`：集中实现阈值、绝对生命周期、续期状态和续期耗时；
- `java-server/src/main/java/com/example/tokenbench/store/MysqlTokenStore.java`：读取 `last_seen_at`，增加条件 `UPDATE`；
- `java-server/src/main/java/com/example/tokenbench/store/RedisTokenStore.java`：使用 `SET XX` 更新 JSON、TTL 和用户索引；
- `java-server/src/main/java/com/example/tokenbench/controller/BenchmarkController.java`：增加 `POST /api/benchmark/session/prepare-renewal` setup 接口；
- `java-server/src/main/java/com/example/tokenbench/controller/TokenController.java`、`AuthController.java`：暴露 `renewed`、`renewalStatus`、`renewalMs` 等响应字段；
- `java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java`：注入续期策略、归一化配置、持久化五个 raw 续期字段；
- `java-server/src/main/resources/application.yml`：加入 `session-max-lifetime-seconds=86400` 和 `renewal-threshold-ratio=0.20`；
- `java-server/src/test/java/com/example/tokenbench/service/TokenServiceTest.java`、`store/TokenStoreRenewalTest.java`、`controller/BenchmarkControllerTest.java`：覆盖策略边界、适配器条件写入和 fixture API 契约。

数据库和压测：

- `database/mysql/001_schema.sql`：新建环境时直接包含五个续期结果字段；
- `database/mysql/002_sliding_session_renewal.sql`：为已有 `tb_benchmark_result` 幂等补充 `renewal_requests`、`renewal_success_requests`、`renewal_failed_requests`、`renewal_rate`、`renewal_p99_ms`；
- `python-loadtest/runner.py`：增加续期 fixture、固定 80/20 调度、renewal P99、summary 中位数/最大失败率和 manifest 续期配置；
- `python-loadtest/test_runner.py`：验证每五个请求的确定性续期位置和 summary 字段；

前端和文档：

- `frontend/src/components/LabPage.vue`：展示续期比例、续期池 TTL、空闲 TTL、绝对生命周期和验证预热配置；
- `frontend/src/components/ComparisonCharts.vue`：增加会话续期表现卡，展示触发率、成功率、失败率和续期 P99；
- `frontend/src/App.vue`、`OverviewPage.vue`、`frontend/src/data/previewData.js`、`frontend/src/style.css`：同步最新结果注释、预览配置和布局样式；
- `README.md`、`docs/EXPERIMENT_DESIGN.md`、`docs/DEMO_RUNBOOK.md`、`docs/RESULT_DATA_DICTIONARY.md`：补充 v2.2 口径、接口、字段和复现步骤；
- `docs/TEST_REPORT_SLIDING_RENEWAL.md`：记录本轮实测环境、验收检查、正式结果和解释边界。

#### 4. 本机正式实验记录

- runId：`run_20261222_165354_0ac4aa`；
- 操作：仅 `verify`；并发：`800、1000、1500、2000`；每档 `5000` 请求；重复 `3` 次；
- 每后端 Token 池 `50000`，真实验证预热 `5000`，续期池剩余 TTL `600 s`，续期比例 `20%`；
- 后端按 `alternating-per-repeat` 调度，正式请求 `120000`，续期请求 `24000`；
- raw `28` 行：`warmup 2`、`warmup_verify 2`、`formal 24`；summary `8` 行；
- 当前批次 MySQL `tb_benchmark_result` 已核对 `28` 行，其中续期请求 `24000`、成功 `24000`、失败 `0`；
- 四个档位 Redis/MySQL 总 QPS 比例分别为 `1.108×、1.115×、1.084×、1.087×`；两边正式错误率均为 `0`；
- MySQL/Redis 续期 P99（ms）分别为：`800: 73.653/49.646`、`1000: 49.306/44.292`、`1500: 49.645/42.707`、`2000: 72.137/58.292`；
- 普通 fixture 验收：两后端均 `valid=true + NOT_NEEDED`；临近过期 fixture 均 `valid=true + RENEWED`；撤销后均 `valid=false`，不再续期。

#### 5. 验证命令和结果

- `D:\apache-maven\bin\mvn.cmd -q -Dmaven.repo.local=D:\maven-repository-tokenbench test`：通过；
- `python -m unittest discover -s python-loadtest -p "test_*.py" -v`：通过；
- `python -m py_compile python-loadtest/runner.py python-loadtest/test_runner.py`：通过；
- `npm.cmd run build`：通过，Vite 21 个模块转换成功；
- `git diff --check`：通过；
- `GET /api/health/ready`：HTTP 200，状态 `UP`；
- 本地 MySQL migration 已执行并确认五个续期字段存在；
- Redis、Java API 和 Vite 前端保持运行，便于继续现场测试；没有提交密码、Token 明文或本机配置文件。

#### 6. 已知边界和答辩口径

这次升级证明的是“在原有完整登录认证链路中加入真实滑动续期后，Redis 的吞吐和续期尾延迟在本机正式批次领先”。它不证明 Redis 在所有 `verify` 档位都天然领先，也不把 Redis 当成 MySQL 的替代品。若某个档位整体 P99 接近甚至 MySQL 略优，应分别查看总链路 P99、续期 P99、QPS 和失败率；共同的验签与 HTTP 成本可能掩盖存储层差距，这正是本实验需要解释的边界。

### CHG-BENCH-035：将续期比例调整为 80% 并完成高活跃会话专项压测

- 日期：2026-12-22
- 来源：用户要求把续期比例从 `20%` 提高到 `80%`，普通验证保留 `20%`，观察 Redis 优势是否更加明显。
- 目标：保持同一完整 `verify` 链路、同一并发档位、同一请求数和同一统计规则，只改变续期请求比例；上一轮 20% 报告继续保留，不覆盖历史证据。

#### 1. 代码调整

- `python-loadtest/runner.py`：默认 `renewalRequestRatio` 从 `0.20` 改为 `0.80`；续期请求选择从“每五个固定取一个”改为确定性累积分配算法。
- 新算法使用 `floor((i+1)×ratio) > floor(i×ratio)` 判断第 `i` 个请求是否进入续期池，并使用 `floor(i×ratio)` 定位续期 Token，确保 5000 个请求准确分配为约 4000 个续期请求和约 1000 个普通请求，不会因 `round(1/0.8)=1` 而错误地把所有请求都变成续期请求。
- `java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java`：默认配置输出 `renewalRequestRatio=0.80`。
- `frontend/src/components/LabPage.vue`：默认 Run Plan 显示 `80% · 每 5 个取 4 个`。
- `python-loadtest/test_runner.py`：改为校验十个请求中八个确定性续期位置和 80% summary 字段。
- `README.md`、`docs/EXPERIMENT_DESIGN.md`、`docs/DEMO_RUNBOOK.md`、`docs/RESULT_DATA_DICTIONARY.md`：同步新默认口径，并明确这是高活跃会话续期压力场景，不代表所有登录流量的平均比例。
- 新增 `docs/TEST_REPORT_SLIDING_RENEWAL_80.md`，保留 20% 与 80% 结果对照。

#### 2. 运行过程和故障边界

- 首次尝试 `run_20261222_183351_06a074` 在 Redis 续期 fixture 准备阶段失败，Java 返回 `RedisConnectionFailureException: Connection refused`；没有产生正式 raw/summary，未纳入性能结论。
- 检查发现 Redis 进程已退出，`D:\Redis\dump.rdb` 仍在，数据没有被删除；使用本机后台方式重新启动 `D:\Redis\redis-server.exe` 后，`/api/health/ready` 恢复为 `UP`。
- 恢复 Redis 后重新执行，避免把服务中断误报为 Redis 性能结果。

#### 3. 80% 正式实验记录

- runId：`run_20261222_183704_14aa56`；
- 操作：仅 `verify`；并发：`800、1000、1500、2000`；每档 `5000` 请求；重复 `3` 次；
- 每后端 Token 池 `50000`，真实验证预热 `5000`，续期池剩余 TTL `600 s`；
- 正式请求 `120000`，续期请求 `96000`，普通验证约 `24000`；raw `28` 行，summary `8` 行；
- 两个后端续期触发率均为 `80%`，续期成功率均为 `100%`，续期失败数均为 `0`，认证错误率均为 `0`；

| 并发 | MySQL QPS | Redis QPS | Redis/MySQL | QPS 优势 | MySQL 总 P99 | Redis 总 P99 | MySQL 续期 P99 | Redis 续期 P99 |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 800 | 3631.750 | 3850.980 | 1.060× | +6.0% | 58.132 ms | 50.856 ms | 57.915 ms | 50.325 ms |
| 1000 | 3515.680 | 3980.650 | 1.132× | +13.2% | 61.967 ms | 49.196 ms | 61.967 ms | 49.998 ms |
| 1500 | 3283.020 | 3450.900 | 1.051× | +5.1% | 63.370 ms | 63.174 ms | 63.830 ms | 64.057 ms |
| 2000 | 3259.690 | 3487.580 | 1.070× | +7.0% | 65.090 ms | 60.492 ms | 65.136 ms | 60.438 ms |

#### 4. 结果判断

- 80% 续期后，Redis 在四个并发档位的吞吐仍全部领先，优势范围为 `5.1%～13.2%`；
- 总体 P99 在 800、1000、2000 并发由 Redis 更低，1500 并发几乎持平；
- 80% 没有带来数量级差距，说明 HMAC、HTTP、Java 调度、JSON 反序列化和同机 MySQL Buffer Pool 仍然是完整链路的重要共同成本；
- 该场景可以作为“高活跃会话续期压力”展示，不能说成所有登录认证请求天然有 80% 会续期；
- 结论仍以 QPS、总体 P99、续期 P99、续期成功率和错误率共同解释，不能只截取 Redis 领先的单一数字。

#### 5. 验证记录

- `python -m unittest discover -s python-loadtest -p "test_*.py" -v`：80% 调度测试通过；
- `python -m py_compile python-loadtest/runner.py python-loadtest/test_runner.py`：通过；
- `npm.cmd run build`：前端仍使用 80% 默认 Run Plan；
- 正式批次状态：`succeeded`，`28` 条 raw、`8` 条 summary；
- 恢复 Redis 后 `GET /api/health/ready`：HTTP 200，状态 `UP`。

### CHG-UI-008：补齐并发档位、可配置续期比例与历史趋势补档

- 日期：2026-12-22
- 来源：用户发现总览只显示 `800～2000`，实验控制台漏掉 `1500、2000`，并要求把会影响实验结果的续期/普通请求比例开放为可选条件，同时核对 API Console 和 Database Explorer。
- 目标：在不丢失上一轮滑动续期设计的前提下，恢复完整的 `10、50、100、200、400、600、800、1000、1500、2000` 并发档位；让界面配置与 Java 实际执行配置一致；把旧的低并发正式测量补回总览坐标，但不覆盖当前批次。

#### 1. 总览趋势数据策略

- `frontend/src/App.vue`：总览请求改为 `/api/bench/results?includeHistory=true&operation=verify`。
- 当前 `bench_summary.csv` 的结果始终具有最高优先级；如果当前批次缺少 `10～600`，前端才接收 `historyRows` 作为缺失档位补充。
- `java-server/src/main/java/com/example/tokenbench/controller/BenchResultController.java`：新增历史补档逻辑，从 `tb_benchmark_result` 读取最近一次成功的 `formal` 测量，按 `backend + operation + concurrency` 聚合重复记录并计算中位数；当前批次存在同一坐标时不重复展示。
- 历史补档只允许 `10、50、100、200、400、600`，避免把旧项目的 `1、500` 等不属于当前演示坐标的档位混入图表。
- 补档数据标记为 `data_source=historical formal median`，含义是“为了连续坐标补充的历史正式测量”，不是伪造的预览值，也不会改变当前批次的胜负结论。
- 当前 80% 续期批次的 `800、1000、1500、2000` 仍来自本次最新结果文件，因此总览最终坐标为 `10～2000`，低档位与高档位的来源边界可追溯。

#### 2. 实验控制台配置恢复与扩展

- `frontend/src/components/LabPage.vue`：默认并发选择扩展为 `10、50、100、200、400、600、800、1000、1500、2000`，用户可以逐档取消或重新选择。
- 新增“续期请求比例（%）”输入，默认 `80%`，范围 `0～100%`，步长 `5%`；新增只读“普通验证比例（%）”，始终自动计算为 `100% - 续期比例`，避免两者输入后不一致。
- 保留并继续开放每档请求数、正式重复次数、Token 预热规模、验证预热请求、续期池剩余 TTL 和请求超时等参数。
- Run Plan 改为实时显示“续期比例 + 普通比例”，不再把 `80%` 写死在前端文案中。
- 删除 Run Plan 底部与用户要求不符的灰色说明块；正式结果文件保留规则仍由 runner 和日志记录，不依赖该视觉说明块。
- 增加简短解释：Token 预热规模负责建立可复用会话池；验证预热请求负责预热验签、连接池和查询链路，两者测量对象不同，因此默认 `50000 / 5000` 并非错误，也不强制设为相同。

#### 3. Java 实际执行配置修正

- `java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java`：默认并发列表同步扩展到 `1500、2000`。
- `python-loadtest/runner.py`、`README.md`、`docs/DEMO_RUNBOOK.md`：同步直接 runner 默认档位和现场复现说明，避免 Java API、前端与命令行入口出现三套并发列表。
- 修复原来的配置不一致：此前前端虽传入 `renewalRequestRatio`，Java 归一化配置却无条件写成 `0.80`；现在服务端会读取并限制到 `0.0～1.0`，前端选择的比例会真实传递给 Python runner、manifest、raw 和 summary。
- 这保证了“界面看起来改了”与“实际实验确实按该比例执行”一致，也保留了服务端边界校验。

#### 4. API Console 顺序核对

- JSON 字段顺序本身不参与协议语义，但为了便于现场演示、截图和答辩对照，`AuthController` 和 `TokenController` 的响应改为显式 `LinkedHashMap`。
- 会话创建固定为：`requestId → backend → sessionId → userId → token → issuedAt → expiresAt → ttlSeconds`。
- 会话验证固定为：`requestId → backend → valid → userId → sessionId → expiresAt → lookupMs → verificationMs → renewed → renewalStatus → renewalMs`。
- 撤销、验证码发送/校验、限流检查和兼容旧 Token 接口也改为显式顺序输出；审计详情内部的无序 Map 不影响前端响应展示。
- 判断：之前字段顺序变化不代表业务错误，主要是 `Map.of` 的迭代顺序不应被当作稳定协议；本次已消除这个不确定性。

#### 5. Database Explorer 现场核对

- `GET /api/explorer/overview?limit=20` 返回正常，当前数据库为 `nosql_token_bench`，检测到 `7` 张 `tb_` 表，Redis 前缀为 `ntb:v2:`。
- 当前 MySQL 结构与续期设计一致：`tb_benchmark_result` 已包含 `renewal_requests`、`renewal_success_requests`、`renewal_failed_requests`、`renewal_rate`、`renewal_p99_ms`；`tb_login_session` 保留 `last_seen_at` 用于 MySQL 续期。
- 当前 Redis Explorer 只显示 `ntb:v2:` 前缀 Key、类型和 TTL，不展示 Token/验证码敏感值；现场已有 Session String 和 user_sessions ZSET，TTL 正常递减。
- 当前表行数较大是正式预热和实验留下的业务数据结果，不是 Explorer 统计错误；`tb_login_session`、`tb_verification_code` 的增长符合当前真实压测会写入 MySQL 的设计。后续若要清理，应单独设计清理入口，不能在只读 Explorer 中隐式删除。

#### 6. 验证记录

- `npm run build`：通过，Vite 21 个模块转换成功。
- `D:\apache-maven\bin\mvn.cmd -Dmaven.repo.local=D:\maven-repository-tokenbench test -q`：通过。
- Java 服务重新打包后已运行在 `8081`；Redis 和前端 Vite 服务保持运行。
- `/api/bench/results?includeHistory=true&operation=verify`：当前批次 `8` 条，补充历史正式记录 `12` 条；在过滤旧坐标后总览使用 `10、50、100、200、400、600、800、1000、1500、2000`。
- `/api/auth/session/create`：HTTP 200，响应字段顺序稳定，Redis 会话创建成功。
- `/api/explorer/overview`：HTTP 200，MySQL 7 张表和 Redis 前缀查询均正常。

### CHG-UI-009：总览八项指标卡取消

- 日期：2026-12-22
- 来源：上一轮尝试将总览指标区扩展为八张卡片，用户随后明确要求删除这八张卡片。
- 处理：已删除总览页面中的八卡指标区及其专用样式；实验结果继续由趋势图、实验控制台和结果解释区域展示。

### CHG-UI-010：并发档位改为单行横向排列

- 日期：2026-12-22
- 来源：实验控制台的并发档位区域原本设置了 `max-width: 500px`，10 个档位在仍有大量可用空间时提前换行，导致 `1500` 和 `2000` 被挤到第二行。
- 修改文件：`frontend/src/style.css`。
- 具体调整：取消并发档位容器的固定最大宽度，设置为占满当前表单宽度；将该容器的 `flex-wrap` 改为 `nowrap`，按钮按照 `10 → 50 → 100 → 200 → 400 → 600 → 800 → 1000 → 1500 → 2000` 继续向右排列。
- 窄屏处理：保留横向滚动能力，窗口不足时只在档位区域横向滚动，不让按钮折行，也不影响下面表单的布局。
- 未修改：并发档位数组、选择逻辑、实验请求参数和后端执行逻辑均未改变。

### CHG-UI-011：删除实验参数区冗余解释

- 日期：2026-12-22
- 来源：用户要求删除实验控制台参数区中关于 Token 预热规模与验证预热请求差异的说明文字。
- 修改文件：`frontend/src/components/LabPage.vue`、`frontend/src/style.css`。
- 处理：删除 `.tb-config-explain` 说明块及其专用样式；保留两个参数本身、字段标签和现有勾选项，不改变实验配置提交逻辑。

### CHG-UI-012：恢复实验批次状态并支持历史结果查看

- 日期：2026-12-22
- 来源：用户发现启动实验后切换到其他页面，再返回实验控制台时看不到正在运行的批次；同时历史实验只能在总览日志中看到索引，无法重新打开结果图表。

#### 1. 问题原因

- `LabPage.vue` 原来把 `runId`、`status`、`running` 和 `resultRows` 全部放在页面组件内部；导航切换会卸载组件，返回时这些响应式状态重新初始化，因此前端不再知道原来的实验批次。
- 历史批次索引接口 `/api/experiments?limit=100` 已经存在，但 `/api/experiments/{runId}/results` 原来只过滤当前 `bench_summary.csv`。runner 每次执行会覆盖当前结果文件，所以旧批次即使在 MySQL 中有正式结果，也无法通过这个接口读出。

#### 2. 实验控制台恢复机制

- `LabPage.vue` 进入时自动读取最近 100 个实验批次；如果发现状态为 `QUEUED` 或 `RUNNING` 的批次，自动恢复 `runId`、状态卡、进度轮询和取消按钮。
- 页面切换不会中断 Java/Python runner；返回实验控制台后会继续读取服务端状态，不依赖原页面是否还存在。
- 实验完成或取消后，批次列表会自动刷新，保证运行状态从“运行中”切换到“完成”或“已取消”。

#### 3. 历史结果查看

- 实验控制台新增“历史实验”区域，展示批次 ID、后端、认证阶段、执行时间、汇总条数、正式请求数、并发档位和续期/普通比例。
- 每条历史批次提供“查看结果”按钮；点击后读取该批次正式汇总，并在下方复用现有的 P99 趋势、吞吐倍率、业务场景和续期表现图表。
- 选择历史批次不会重新执行实验，也不会改变当前配置；如果选择的批次仍在运行，则页面恢复该批次的实时进度。

#### 4. 后端历史结果读取

- `BenchResultController.resultsForRun(runId)` 新增按 `run_id` 从 `tb_benchmark_result` 查询 `formal` 原始记录，并按 `backend + operation + concurrency` 聚合重复次数，计算与当前摘要一致的中位数指标。
- `ExperimentController` 的批次结果接口改为调用该 MySQL 批次查询，因此历史结果不再依赖当前被覆盖的 `bench_summary.csv`。
- 返回字段保持前端图表兼容，包括 QPS、P50/P95/P99、错误率、续期请求数、续期成功率、续期 P99 和正式重复次数。

#### 5. 验证重点

- 先启动一场实验，在运行中切换到总览或其他模块，再返回实验控制台，应恢复同一个 `runId` 和运行状态。
- 实验完成后从“历史实验”点击该批次，应能重新显示图表；再切换到其他历史批次，图表应随所选 `runId` 更新。
- 当前配置参数、runner 调度、结果文件写入和实验取消逻辑均未改变。

#### 6. 现场批次恢复记录

- 批次 `run_20261222_221157_7174a1` 在 Java 服务重新部署时失去运行监控，数据库中原状态停留在 `RUNNING`，但没有对应的活跃 runner 进程，因此不是仍在执行的实验。
- 已将该批次在 `tb_benchmark_run` 中标记为 `FAILED`，错误原因记录为“Java 服务重启导致实验监控中断”，并同步修正运行状态文件；已写入的正式结果没有删除。
- 这样总览和实验控制台会显示真实的“已中断”，不会把一个已经停止的批次误显示为“运行中”，也不会误导后续历史结果分析。

### CHG-UI-013：历史实验完整分析视图与取消/中断状态

- 日期：2026-12-22
- 来源：用户反馈历史实验列表信息过少，无法像刚完成的实验一样查看两种后端的完整对比指标；同时取消按钮和服务异常中断需要在历史状态中明确区分。

#### 1. 历史结果展示升级

- 新增 `frontend/src/components/HistoryResultDetail.vue`，历史批次点击“查看完整结果”后，不再只显示批次 ID、请求数和重复次数。
- 增加实验配置摘要：执行耗时、单档请求数、正式重复次数、Token 池大小、续期/普通比例和最高并发档位。
- 增加四组对比摘要卡：吞吐能力、尾延迟、稳定性、会话续期；每组同时列出 Redis 与 MySQL 的实际值和结论。
- 增加认证阶段对比矩阵：每个阶段在最高并发档位展示 Redis/MySQL QPS、吞吐倍率、P99、成功率及阶段结论。
- 继续复用现有 `ComparisonCharts`，历史批次会显示 P99 尾延迟趋势、吞吐倍率、认证业务场景柱状图和会话续期表现，不重新执行实验，也不依赖当前被覆盖的 CSV 文件。
- 历史列表的辅助信息补充 Token 预热、验证预热和超时参数；按钮改为“查看完整结果”，避免用户误以为只查看批次索引。

#### 2. 状态语义升级

- 新增 `INTERRUPTED` 状态及“已中断”展示文案；`CANCELLED` 仍单独展示为“已取消”，普通 runner 异常仍展示为“失败”。
- `ExperimentService` 在服务启动和历史接口读取时检查遗留的 `RUNNING/QUEUED` 批次；没有对应活跃 runner 的批次会被标记为 `INTERRUPTED`，并写回状态文件与数据库索引。
- Java 监控线程被中断时使用 `INTERRUPTED` 状态；操作日志增加“实验中断”动作，前端总览、实验控制台和操作日志均可识别该状态。
- 现场批次 `run_20261222_221157_7174a1` 已从 `FAILED` 修正为 `INTERRUPTED`，原因保留为 Java 服务重启导致监控中断，已写入的结果没有删除。

#### 3. 验证记录

- `npm.cmd run build`：通过。
- Maven 后端测试：通过，仅有 Mockito 在当前 JDK 下动态代理的兼容性提示。
- Maven 打包并重启 Java 服务：通过，`/api/health/summary` 返回 `UP`。
- 浏览器验证历史成功批次 `run_20261222_183704_14aa56`：显示 4 组摘要卡、1 行阶段矩阵和 1 组完整图表；中断批次显示“已中断”。

### CHG-UI-014：实验历史日期筛选分页与登录限流首页基线

- 日期：2026-12-22
- 来源：用户要求实验控制台历史批次与总览页面采用一致的日期选择和分页交互，并将总览初始化聚焦到最能体现 Redis 与 MySQL 差异的登录限流阶段。

#### 1. 实验控制台历史批次

- `LabPage.vue` 新增历史实验日期选择器，使用批次结束时间优先、开始时间兜底生成日期索引。
- 历史批次固定每页展示 3 场，增加首页、上一页、页码输入、下一页和末页；选择日期后重新计算过滤结果和总页数。
- 日期筛选结果为空时显示“当天没有已记录的对比实验”，清除日期后恢复全部批次。
- 切换历史日期时清除当前已加载的历史结果，避免结果详情与当前筛选日期不一致；刷新历史时保留当前筛选条件。

#### 2. 总览登录限流初始化口径

- `App.vue` 的正式结果查询改为请求 `operation=rate_limit` 的历史补充数据。
- 当当前 `bench_summary.csv` 没有登录限流阶段时，自动合并最近一次正式登录限流结果作为首页基线；当前结果中存在登录限流时仍优先使用当前结果。
- 首页指标、认证阶段吞吐趋势和性能分解均默认聚焦 `rate_limit`，并显示 `RATE LIMIT BASELINE`，明确这是最近正式登录限流结果而不是伪造数据。
- `ThroughputChart.vue` 原有阶段优先级仍保持 `登录限流 → Token 验证 → 验证码校验`，因此首页趋势图也会先展示登录限流曲线。

#### 3. 验证记录

- `npm.cmd run build`：通过。
- 浏览器验证实验控制台：默认每页 3 条、18 场历史实验显示为 6 页；选择 `2026-12-22` 后显示 17 场并保持 6 页；恢复全部日期后恢复 18 场。
- 浏览器验证总览：聚焦阶段显示为“登录限流”，数据模式显示为 `RATE LIMIT BASELINE`，吞吐倍率和 P99 图表随登录限流数据变化。

### CHG-RUN-016：修复高并发后验证码测试池准备失败

- 日期：2026-12-22
- 来源：批次 `run_20261222_224543_300cdf` 在正式实验开始前失败，界面提示“验证码固定测试池准备失败：mysql / {}”。

#### 1. 诊断结论

- 失败位置：`python-loadtest/runner.py` 的 `prepare_verification_fixture`，首次进入 `code_verify` 阶段、后端为 MySQL 时失败，进度为 0%，不是验证码参数或并发档位本身不合法。
- 现场 MySQL 返回 `Too many connections`；数据库 `max_connections=151`，而 `java-server/src/main/resources/application.yml` 原来把 Hikari `maximum-pool-size` 配置为 200，连接池上限超过了本机数据库能够接受的连接数。
- runner 原来把连接超时、连接重置等异常统一转成空字典 `{}`，因此前端无法看到“连接数达到上限”这一真实原因。

#### 2. 修复内容

- Hikari 最大连接数调整为 64，最小空闲连接调整为 8，并设置连接等待超时 15 秒，为 MySQL 管理连接和其他客户端留出余量。
- runner 的 HTTP 异常结果增加 `error` 与 `message` 字段；后续失败会显示 timeout、ConnectionResetError 等可定位原因，不再只显示 `{}`。
- 对当前失败批次的状态文件和数据库错误说明补充了真实根因；该批次仍保留为“失败”，没有伪装成成功，也没有删除已有结果。
- 诊断过程中创建的 `bench_diag_`、`bench_diag_fix_` 验证码记录已按精确前缀清理，共清理 4,001 条，不影响正式实验数据。

#### 3. 验证记录

- Java 服务重新打包启动成功，健康诊断：Java、MySQL、Redis、schema 均为 `UP`。
- Java 服务启动后 MySQL `Threads_connected=9`，不再触碰 151 的数据库连接上限。
- MySQL 验证码固定测试池准备 2,000 条返回 HTTP 200，说明原失败接口在修复后的连接池配置下可以正常完成。
- `python -m py_compile runner.py`：通过。

### CHG-RUN-017：修复长时间高并发后偶发 `WinError 10053`

- 日期：2026-12-22
- 来源：批次 `run_20261222_225924_106985` 在前置阶段已经完成后，进入 MySQL 验证码固定测试池准备时失败，状态信息为 `ConnectionAbortedError / WinError 10053`；浏览器同时短暂出现 `Failed to fetch`。

#### 1. 诊断结论

- Java 服务没有退出，失败点仍然是 runner 到 Java 的 HTTP 请求，而不是 MySQL 密码、Redis 服务或 schema 缺失。
- 当前批次包含 10、50、100、200、400、600、800、1000、1500、2000 共 10 个并发档位，且每档重复 3 次；在 2000 并发阶段会短时间创建大量本地 HTTP worker 连接。
- 原 runner 只在异常发生时关闭单个连接，阶段结束后没有集中回收成功请求留下的 keep-alive socket。Windows 连接尚未及时回收时，下一阶段的准备请求可能遇到本机主动中止连接，从而返回 10053；前端轮询同一 Java 端口时也可能短暂出现 `Failed to fetch`。
- 单独复现 2000 并发验证码校验后，Java 健康接口和验证码准备接口均可恢复，说明这是长时间多阶段压测后的连接回收窗口，而不是固定的业务数据错误。

#### 2. 修复内容

- `python-loadtest/runner.py` 增加 HTTP 连接登记表；每个正式阶段的线程池完全退出后，集中关闭该阶段创建的连接，避免陈旧 socket 和本机临时端口持续累积到下一阶段。
- 验证码固定测试池和 Session 续期测试池的准备请求改用独立的前置请求策略：超时时间至少 60 秒，并仅对 `timeout`、`ConnectionAbortedError`、`ConnectionResetError`、`BrokenPipeError`、`RemoteDisconnected` 以及 WinError 10053/10054 做最多 3 次间隔重试。
- 重试只作用于实验准备动作，不作用于正式压测请求，因此不会把重试成功的请求计入 QPS、延迟、错误率或重复次数，也不会改变正式统计口径。
- 保留原有异常字段 `error` 和 `message`，后续如果连续重试仍失败，界面会显示最后一次具体连接原因，不再降级成空对象。
- `frontend/src/api.js` 对幂等 GET 请求增加两次短间隔重试；总览、实验状态轮询、历史查询遇到短暂网络中断时先自动恢复，连续失败后显示“Java 服务连接暂时中断，请检查健康诊断后重试”。POST 创建实验和业务演示请求不自动重试，避免重复执行。

#### 3. 验证记录

- `python -m py_compile runner.py`：通过。
- `git diff --check -- python-loadtest/runner.py`：通过，仅有 Git 的换行提示。
- 使用 2000 并发进行 2,000 次 MySQL 验证码查询，结果 `success=2000`、`errors=0`；紧接着准备 2,000 条 MySQL 验证码固定测试数据，HTTP 200，耗时约 71 ms。
- 诊断产生的 `bench_diag%` 验证码记录已清理，共清理 4,000 条；不影响课程实验数据。

### CHG-RUN-018：避免重跑长实验触发 `WinError 10048`

- 日期：2026-12-22
- 来源：批次 `run_20261222_231629_842d95` 在同一类验证码准备阶段再次失败，但错误已从 10053 变为 `OSError / WinError 10048`，提示本机套接字地址只能使用一次。

#### 1. 复盘上一轮修复的副作用

- CHG-RUN-017 解决了连接对象没有及时释放的问题，但“每个正式阶段结束就关闭全部 worker 连接”的策略会让 Windows 在长实验中产生大量 `TIME_WAIT` 临时端口。
- 当前实验包含 10 个并发档位、3 次重复、3 个业务操作和两个后端；每个阶段反复创建线程池和 HTTP 连接，重跑时会放大端口回收窗口。
- 因此 10048 不是 MySQL 连接上限，也不是 Java 服务崩溃，而是本机压测客户端创建连接过于频繁造成的端口复用冲突。简单增加重试无法根治，因为重试本身还会继续申请新端口。

#### 2. 最终修复

- `runner.py` 增加整场实验级别的共享 `ThreadPoolExecutor`，容量取最高并发档位，所有预热、正式阶段和后续业务阶段复用同一批 worker。
- 共享池模式下按照当前逻辑并发逐批提交请求，低并发档位不会因为共享池上限较大而偷偷超发；2000 档位仍然可以提交 2000 个并发请求。
- HTTP keep-alive 连接不再在每个阶段强制关闭，而是在整场实验完成或失败后统一关闭，避免阶段之间反复进入 Windows 临时端口等待回收状态。
- 独立调用 `run_requests` 的测试路径仍然保留自有线程池和自有清理，避免影响脚本级回归测试。

#### 3. 回归记录

- 连续两轮 2000 并发 MySQL 验证码查询均为 `2000 成功 / 0 错误`，耗时约 458 ms 和 463 ms。
- 两轮之间没有重建线程池，HTTP 连接登记数量保持在实际使用规模，整场关闭后登记数量为 0。
- Python 脚本编译检查通过；此前的前端构建和 Java、MySQL、Redis 健康检查仍然通过。

### CHG-UI-015：按认证阶段区分会话续期指标的适用范围

- 日期：2026-12-22
- 来源：实验控制台和总览在切换到登录限流、验证码校验时，“会话续期表现”卡片显示 Redis/MySQL 均为 0 个样本，容易被误认为这两个阶段没有实验结果。

#### 1. 诊断结论

- 当前正式汇总并未缺少登录限流和验证码校验数据。最近成功批次 `run_20261222_234414_5066b2` 共返回 60 条汇总，`rate_limit` 和 `code_verify` 各有 20 条记录，QPS 与 P99 均为非零值。
- 现场页面的 P99 尾延迟、吞吐倍率和认证业务场景对比均能正确显示这些记录；问题只出现在会话续期卡片。
- 原因是 `ComparisonCharts.vue` 用“全部结果中是否存在续期字段”作为全局判断。由于同一场实验包含 `verify` 阶段的续期字段，切换到 `rate_limit` 或 `code_verify` 后仍会渲染续期卡片，但这两个阶段本身不执行 Session 续期，因此只能得到 0 样本。

#### 2. 修复内容

- 续期指标改为按当前选择的认证阶段和并发档位判断，不再使用其他阶段的数据触发渲染。
- Token 验证阶段继续显示 Redis/MySQL 的续期触发率、成功率、续期 P99 和失败率。
- 登录限流与验证码校验阶段改为在同一位置展示该阶段的 QPS、P99 尾延迟和成功率；这些阶段不执行会话续期，因此不再用 0 值制造“没有数据”的歧义。
- 总览和实验控制台共用同一 `ComparisonCharts` 组件，因此两处页面同时修正，真实 QPS/P99 数据不做修改。

#### 3. 验证记录

- 接口核验：`rate_limit` 与 `code_verify` 均有 Redis/MySQL 正式汇总，600 并发档位也能读到非零 QPS/P99。
- 页面复现：总览默认登录限流时，吞吐趋势、P99、倍率和业务场景图均有数据；原续期卡片错误显示 0 样本。
- 前端修复后重新构建，并在总览和实验控制台分别切换 `verify`、`rate_limit`、`code_verify` 验证阶段文案与指标显示。

### CHG-REF-001：清理旧入口与无引用前端代码

- 日期：2026-12-23
- 来源：功能升级完成后进行工程化清理，删除已经不参与当前系统运行的旧入口、占位组件和重复状态字段，降低后续维护成本。

#### 1. 已清理内容

- 删除 `frontend/src/components/PlaceholderPage.vue`：五个正式页面已经全部由真实业务组件承载，不再使用早期占位页面。
- 删除 `frontend/src/components/EChart.vue`，并移除未使用的 `echarts`、`zrender` 和 `tslib` 依赖；当前图表全部由 `ThroughputChart.vue` 和 `ComparisonCharts.vue` 的轻量 SVG 实现完成。
- 删除 `python-loadtest/bench.py` 和 `python-loadtest/analyze.py`：两者只服务旧的单后端 `bench_result.csv` 流程，当前正式入口已经统一为 `runner.py` 及 `bench_raw.csv`、`bench_summary.csv`、`bench_manifest.json` 三层结果契约。
- 删除 `previewData.js` 中未被页面读取的 `pageConfigs`、空的旧 `baselineRows` 和旧版预览字段；`App.vue` 不再计算未被 UI 使用的旧版 P50/P99、错误率和续期摘要状态。
- 更新 README 和 `BenchResultController` 的说明，移除“旧脚本仍保留为兼容入口”的失效描述。

#### 2. 有意保留内容

- `frontend/design-preview.html` 暂时保留为视觉设计演进归档，当前正式入口不引用它。
- `docs/plans/` 和 `docs/specs/` 下的设计计划与规格、数据库迁移脚本、正式报告与升级日志保留，用于复现设计决策和数据库升级过程。
- `application-local.yml`、Python 虚拟环境、运行日志和本机压测结果属于本机运行资产，未纳入 Git，也未在本次清理中删除，避免影响现有演示环境和历史数据。

#### 3. 验证记录

- `npm.cmd run build`：通过，前端构建已不再包含 ECharts 依赖。
- `python -m unittest discover -s . -p 'test_*.py' -v`：2 个 Python 测试通过。
- `D:\apache-maven\bin\mvn.cmd test -o`：13 个 Java 测试通过。
- 删除项在正式源码和 README 中无残留引用；历史升级日志和设计计划中的旧文件名仅作为历史记录保留。

## 下一步门禁

视觉方案、Vue 壳层、v2.1 后端基础、真实联调、登录认证三阶段实验、项目操作日志、多维结果展示、20% 续期基线和 80% 高活跃续期专项均已完成。后续如果继续扩大请求量，必须沿用本日志记录的路由契约、数据审计和结果文件规则；不得把失败批次或旧 `bench_result.csv` 当作 v2.2 正式统计。
