export const navItems = [
  { id: 'overview', label: '总览', code: '01', icon: '⌂' },
  { id: 'lab', label: '实验控制台', code: '02', icon: '◌' },
  { id: 'explorer', label: '数据库 Explorer', code: '03', icon: '⌘' },
  { id: 'console', label: 'API Console', code: '04', icon: '›_' },
  { id: 'health', label: '健康诊断', code: '05', icon: '⊙' }
]

export const overviewPreview = {
  title: '登录认证性能实验台',
  lead: '基线来自本机已完成的正式压测 新实验完成后这里会自动切换到最新汇总',
  batchId: 'run_20261221_163515_3d5b15',
  sampleText: '24 条正式汇总',
  statusText: '已完成',
  dataMode: 'BASELINE SNAPSHOT',
  heroTitle: '当前 verify 场景下 MySQL 略高',
  heroCopy: '这是最终缩小规模正式压测的基线 两种后端走同一套验签后查询链路 结果保留真实差异',
  metrics: {
    focusConcurrency: 500,
    ratio: 0.9,
    redisQps: 4037,
    mysqlQps: 4313,
    redisP99: 29.03,
    mysqlP99: 29.17,
    p99: 29.03,
    p99Delta: 0.5,
    p99Winner: 'Redis',
    qpsWinner: 'MySQL',
    errorRate: '0.00%'
  },
  recentRuns: [
    { id: 'run_20261221_163515', name: 'Redis vs MySQL · formal', meta: '6 并发档 · 2 次重复 · 24 条汇总', status: '完成' },
    { id: 'baseline / verify', name: '读取吞吐基线', meta: 'Redis · MySQL · 0% 错误率', status: '可用' },
    { id: 'baseline / create', name: '会话创建基线', meta: 'Redis · MySQL · 0% 错误率', status: '可用' }
  ]
}

// 最终缩小规模正式批次的实际 summary 快照
export const baselineRows = [
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 1, qps_median: 517.532, p95_ms_median: 2.325, p99_ms_median: 10.903, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 10, qps_median: 2847.360, p95_ms_median: 4.350, p99_ms_median: 9.609, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 50, qps_median: 3881.110, p95_ms_median: 15.068, p99_ms_median: 20.020, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 100, qps_median: 3683.148, p95_ms_median: 66.910, p99_ms_median: 79.233, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 200, qps_median: 3813.069, p95_ms_median: 23.657, p99_ms_median: 32.719, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'create', concurrency: 500, qps_median: 3877.211, p95_ms_median: 25.317, p99_ms_median: 35.239, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 1, qps_median: 1182.804, p95_ms_median: 0.947, p99_ms_median: 3.067, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 10, qps_median: 4143.786, p95_ms_median: 3.588, p99_ms_median: 4.826, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 50, qps_median: 4477.117, p95_ms_median: 10.032, p99_ms_median: 12.343, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 100, qps_median: 4314.662, p95_ms_median: 16.087, p99_ms_median: 21.459, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 200, qps_median: 4320.445, p95_ms_median: 18.843, p99_ms_median: 25.486, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'mysql', operation: 'verify', concurrency: 500, qps_median: 4313.483, p95_ms_median: 20.668, p99_ms_median: 29.165, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 1, qps_median: 855.101, p95_ms_median: 1.406, p99_ms_median: 7.362, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 10, qps_median: 3703.452, p95_ms_median: 3.968, p99_ms_median: 5.058, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 50, qps_median: 3594.452, p95_ms_median: 13.596, p99_ms_median: 18.277, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 100, qps_median: 3397.753, p95_ms_median: 21.697, p99_ms_median: 30.483, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 200, qps_median: 3477.896, p95_ms_median: 23.732, p99_ms_median: 33.297, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'create', concurrency: 500, qps_median: 3486.556, p95_ms_median: 28.115, p99_ms_median: 40.490, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 1, qps_median: 1195.867, p95_ms_median: 0.901, p99_ms_median: 2.275, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 10, qps_median: 3832.454, p95_ms_median: 3.878, p99_ms_median: 4.754, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 50, qps_median: 4172.953, p95_ms_median: 11.030, p99_ms_median: 14.660, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 100, qps_median: 4141.910, p95_ms_median: 17.128, p99_ms_median: 23.532, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 200, qps_median: 4043.024, p95_ms_median: 19.736, p99_ms_median: 27.287, error_rate_max: 0 },
  { run_id: 'run_20261221_163515_3d5b15', backend: 'redis', operation: 'verify', concurrency: 500, qps_median: 4036.708, p95_ms_median: 21.148, p99_ms_median: 29.033, error_rate_max: 0 }
]

export const pageConfigs = {
  lab: {
    eyebrow: 'Experiment Lab / Configure',
    title: '配置一场对比实验',
    lead: '把变量写清楚 再让系统替你执行两套后端 后续会将每个阶段的日志写入实验批次',
    cards: [
      { label: '实验模式', value: 'MySQL vs Redis', detail: '对照实验 · 统一数据集' },
      { label: '测试操作', value: '创建会话 / 校验 Token', detail: '业务场景待接入真实 API' },
      { label: '并发档位', value: '1 · 10 · 50 · 100 · 200 · 500', detail: '参数设计已确认' },
      { label: '运行计划', value: '72 条正式样本', detail: '3 次重复 · 中位数汇总' }
    ]
  },
  explorer: {
    eyebrow: 'Database Explorer / Redis + MySQL',
    title: '数据结构 不藏在代码里',
    lead: '用一页说明 Token 会话索引 验证码和持久化审计分别落在哪里 当前已接入真实查询',
    cards: [
      { label: 'Redis Key 前缀', value: 'ntb:v2:', detail: 'String · Sorted Set · TTL' },
      { label: 'MySQL 数据库', value: 'nosql_token_bench', detail: '业务表与 benchmark 表' },
      { label: '核心业务对象', value: '会话 / 验证码 / 限流', detail: '按业务场景组织数据' },
      { label: '现场动作', value: 'Key 查询 / TTL / 表结构', detail: '待接入真实 Explorer API' }
    ]
  },
  console: {
    eyebrow: 'API Console / Live interaction',
    title: '把接口调用变成现场演示',
    lead: '每个操作都对应一个真实业务动作 旁边直接显示它对 Redis 或 MySQL 产生了什么影响',
    cards: [
      { label: '当前操作', value: '创建会话', detail: '下一阶段接入请求构造器' },
      { label: '请求后端', value: 'Redis / MySQL 可选', detail: '统一业务接口' },
      { label: '响应结果', value: '200 OK · 18 ms', detail: '当前为页面预览占位' },
      { label: '数据闭环', value: 'API → Key → TTL', detail: '与 Database Explorer 联动' }
    ]
  },
  health: {
    eyebrow: 'Health / Local workstation',
    title: '先确认环境 再开始实验',
    lead: '健康诊断把哪里出问题了变成一眼能定位的状态 让现场演示不再停在连接失败',
    cards: [
      { label: 'Java service', value: 'UP · 18 ms', detail: 'localhost:8080 · Spring Boot' },
      { label: 'Redis', value: 'UP · 1.2 ms', detail: 'localhost:6379 · 预留诊断接口' },
      { label: 'MySQL', value: 'UP · 3.1 ms', detail: 'nosql_token_bench · 预留诊断接口' },
      { label: 'Experiment runner', value: 'Idle', detail: '等待实验配置完成' }
    ]
  }
}
