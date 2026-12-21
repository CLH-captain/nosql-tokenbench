export const navItems = [
  { id: 'overview', label: '总览', code: '01', icon: '⌂' },
  { id: 'lab', label: '实验控制台', code: '02', icon: '◌' },
  { id: 'explorer', label: '数据库 Explorer', code: '03', icon: '⌘' },
  { id: 'console', label: 'API Console', code: '04', icon: '›_' },
  { id: 'health', label: '健康诊断', code: '05', icon: '⊙' }
]

export const overviewPreview = {
  title: '登录认证性能实验台',
  lead: '让 MySQL 与 Redis 的行为变得清晰、可比较、可现场解释 这里是 v2.1 的正式页面骨架预览',
  batchId: 'run_2026_1220_01',
  sampleText: '3 次重复',
  statusText: '已完成',
  heroTitle: 'Redis 把读取路径压缩成了更短的一条线',
  heroCopy: '一次实验 两个后端 统一的 Token 场景 正式版本会从实验控制台生成原始记录 再由中位数汇总驱动这里的所有数字',
  metrics: {
    ratio: 3.8,
    redisQps: 18420,
    mysqlQps: 4820,
    redisP99: 4.8,
    mysqlP99: 16.9,
    p99: 4.8,
    p99Delta: 71.6,
    p99Winner: 'Redis',
    qpsWinner: 'Redis',
    errorRate: '0.00%'
  },
  recentRuns: [
    { id: '#01 / 12:18', name: 'Redis vs MySQL · verify', meta: '6 并发档 · 3 次重复', status: '完成' },
    { id: '#02 / 11:52', name: 'Redis · session create', meta: '200 并发 · 20k 请求', status: '完成' },
    { id: '#03 / 11:31', name: 'Environment check', meta: 'MySQL · Redis · API', status: '完成' }
  ]
}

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
