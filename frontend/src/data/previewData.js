export const navItems = [
  { id: 'overview', label: '总览', code: '01', icon: '⌂' },
  { id: 'lab', label: '实验控制台', code: '02', icon: '◌' },
  { id: 'explorer', label: '数据库 Explorer', code: '03', icon: '⌘' },
  { id: 'console', label: 'API Console', code: '04', icon: '›_' },
  { id: 'health', label: '健康诊断', code: '05', icon: '⊙' }
]

export const overviewPreview = {
  title: '登录认证性能实验台',
  lead: '同一场实验拆解登录认证的关键阶段 让 Redis 和 MySQL 在真实业务动作中分别接受比较',
  batchId: '等待新的正式实验',
  sampleText: '待生成阶段汇总',
  statusText: '待执行',
  dataMode: 'READY',
  heroTitle: '准备一场登录认证阶段实验',
  heroCopy: '正式结果将只使用 Token 验证 登录限流和验证码校验三个阶段 不再使用旧的 create 基线',
  metrics: {
    hasData: false,
    focusOperation: 'rate_limit',
    stageLabel: '登录限流',
    focusConcurrency: 600,
    ratio: 0,
    redisQps: 0,
    mysqlQps: 0,
    redisP99: 0,
    mysqlP99: 0,
    p99: 0,
    p99Delta: 0,
    p99Winner: '等待结果',
    qpsWinner: '等待结果',
    errorRate: '—'
  },
  recentRuns: []
}

// 新正式实验完成前不展示旧批次结果，避免旧的 create/verify 结论继续充当当前基线。
export const baselineRows = []

export const pageConfigs = {
  lab: {
    eyebrow: 'Experiment Lab / Configure',
    title: '配置一场对比实验',
    lead: '把变量写清楚 再让系统替你执行两套后端 后续会将每个阶段的日志写入实验批次',
    cards: [
      { label: '实验模式', value: 'MySQL vs Redis', detail: '对照实验 · 统一数据集' },
      { label: '测试阶段', value: 'Token / 限流 / 验证码', detail: '同一场登录认证实验' },
      { label: '并发档位', value: '10 · 50 · 100 · 200 · 400 · 600', detail: '本机演示默认值' },
      { label: '运行计划', value: '36 条阶段汇总', detail: '2 次重复 · 中位数汇总' }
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
      { label: '当前操作', value: '验签 / 限流 / 验码', detail: '真实业务请求构造器' },
      { label: '请求后端', value: 'Redis / MySQL 可选', detail: '统一业务接口' },
      { label: '响应结果', value: '状态 · 耗时 · backend', detail: '按实际 API 返回' },
      { label: '数据闭环', value: 'API → Key → TTL', detail: '与 Database Explorer 联动' }
    ]
  },
  health: {
    eyebrow: 'Health / Local workstation',
    title: '先确认环境 再开始实验',
    lead: '健康诊断把哪里出问题了变成一眼能定位的状态 让现场演示不再停在连接失败',
    cards: [
      { label: 'Java service', value: 'UP · 实时检查', detail: 'Spring Boot · /api/health/ready' },
      { label: 'Redis', value: 'UP · PING', detail: 'localhost:6379 · Key/TTL 检查' },
      { label: 'MySQL', value: 'UP · SELECT 1', detail: 'nosql_token_bench · schema 检查' },
      { label: 'Experiment runner', value: 'Idle / Running', detail: '按当前批次返回状态' }
    ]
  }
}
