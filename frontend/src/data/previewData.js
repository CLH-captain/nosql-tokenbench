export const navItems = [
  { id: 'overview', label: '实验总览', code: '01', icon: '⌂' },
  { id: 'lab', label: '实验工作台', code: '02', icon: '◌' },
  { id: 'explorer', label: '数据结构 Explorer', code: '03', icon: '⌘' },
  { id: 'console', label: 'API Console', code: '04', icon: '›_' },
  { id: 'health', label: '健康诊断', code: '05', icon: '⊙' }
]

export const concurrencyLevels = [10, 50, 100, 200, 400, 600, 800, 1000, 1500, 2000]

export const overviewPreview = {
  title: '登录认证性能实验台',
  lead: '以统一认证入口比较 Redis 与 MySQL 在 Token 验证、登录限流和验证码校验阶段的吞吐与尾延迟表现',
  batchId: '等待新的正式实验',
  sampleText: '待生成阶段汇总',
  statusText: '待执行',
  dataMode: 'READY',
  heroTitle: '登录认证性能实验台',
  heroCopy: '正式结果基于统一请求口径比较内存型 KV 存储与关系型持久化存储',
  metrics: {
    hasData: false,
    focusOperation: 'rate_limit',
    stageLabel: '登录限流',
    focusConcurrency: 600,
    ratio: 0,
    ratioPrecise: 0,
    redisQps: 0,
    mysqlQps: 0,
    redisP50: 0,
    mysqlP50: 0,
    p50: 0,
    p50Delta: 0,
    p50Winner: '等待结果',
    redisP99: 0,
    mysqlP99: 0,
    p99: 0,
    p99Delta: 0,
    p99Winner: '等待结果',
    qpsWinner: '等待结果',
    errorRate: '—',
    renewalVisible: false,
    renewalRate: 0,
    renewalSuccessRate: 0,
    summaryRows: 0,
    formalRepetitions: 0,
    currentLevelMin: 0,
    currentLevelMax: 0,
    currentLevelCount: 0
  },
  recentRuns: []
}

// 新正式实验完成前不展示旧批次结果，避免旧的 create/verify 结论继续充当当前基线。
export const baselineRows = []

export const pageConfigs = {
  lab: {
    eyebrow: 'Experiment Lab / Configure',
    title: '配置一场对比实验',
    lead: '固定请求参数与统计口径后 由同一套业务接口执行两种存储后端的阶段性对照测量',
    cards: [
      { label: '实验模式', value: 'MySQL vs Redis', detail: '对照实验 · 统一数据集' },
      { label: '测试阶段', value: 'Token / 限流 / 验证码', detail: '同一场登录认证实验' },
      { label: '并发档位', value: '10 · 50 · 100 · 200 · 400 · 600 · 800 · 1000 · 1500 · 2000', detail: '本机演示默认值' },
      { label: '运行计划', value: '48 条阶段汇总', detail: '交替后端 · 验证预热排除' }
    ]
  },
  explorer: {
    eyebrow: 'Database Explorer / Redis + MySQL',
    title: '数据结构 不藏在代码里',
    lead: '展示会话索引 验证码 限流状态与持久化审计在两种存储后端中的结构映射 当前已接入真实查询',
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
    lead: '通过真实业务 API 观察会话 验证码与限流操作对 Redis 或 MySQL 数据状态的影响',
    cards: [
      { label: '当前操作', value: '验签 / 限流 / 验码', detail: '真实业务请求构造器' },
      { label: '请求后端', value: 'Redis / MySQL 可选', detail: '统一业务接口' },
      { label: '响应结果', value: '状态 · 耗时 · backend', detail: '按实际 API 返回' },
      { label: '数据闭环', value: 'API → Key → TTL', detail: '与 Database Explorer 联动' }
    ]
  },
  health: {
    eyebrow: 'Health / Local workstation',
    title: '先确认环境 再开始实验',
    lead: '从 Java 服务 数据库连接 数据结构 结果目录与 runner 状态定位本机实验环境',
    cards: [
      { label: 'Java service', value: 'UP · 实时检查', detail: 'Spring Boot · /api/health/ready' },
      { label: 'Redis', value: 'UP · PING', detail: 'localhost:6379 · Key/TTL 检查' },
      { label: 'MySQL', value: 'UP · SELECT 1', detail: 'nosql_token_bench · schema 检查' },
      { label: 'Experiment runner', value: 'Idle / Running', detail: '按当前批次返回状态' }
    ]
  }
}
