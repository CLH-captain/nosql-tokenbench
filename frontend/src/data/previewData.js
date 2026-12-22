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
  dataMode: 'READY',
  metrics: {
    hasData: false,
    focusOperation: 'rate_limit',
    stageLabel: '登录限流',
    ratio: 0,
    qpsWinner: '等待结果'
  },
  recentRuns: []
}
