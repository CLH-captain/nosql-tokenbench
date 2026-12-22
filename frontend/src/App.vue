<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import AppShell from './components/AppShell.vue'
import ActivityDrawer from './components/ActivityDrawer.vue'
import OverviewPage from './components/OverviewPage.vue'
import LabPage from './components/LabPage.vue'
import ExplorerPage from './components/ExplorerPage.vue'
import ConsolePage from './components/ConsolePage.vue'
import HealthPage from './components/HealthPage.vue'
import { apiGet } from './api'
import { concurrencyLevels, navItems, overviewPreview } from './data/previewData'

const activeView = ref('overview')
const now = ref(new Date())
const activityOpen = ref(false)
const metrics = ref({ ...overviewPreview.metrics })
const liveData = ref({ ...overviewPreview, live: false })
const healthState = ref(null)
const liveRows = ref([])
const historicalRows = ref([])
const chartRows = computed(() => {
  if (!liveRows.value.length) return []
  const existing = new Set(liveRows.value.map(row => `${row.backend}|${row.operation || row.op}|${row.concurrency}`))
  const supplemental = historicalRows.value.filter(row => {
    const key = `${row.backend}|${row.operation || row.op}|${row.concurrency}`
    return !existing.has(key)
  })
  return [...liveRows.value, ...supplemental]
})
const supportedStages = ['verify', 'rate_limit', 'code_verify']

function stageLabel(operation) {
  return {
    verify: 'Token 验证',
    rate_limit: '登录限流',
    code_verify: '验证码校验'
  }[operation] || operation
}

function backendLabel(backend) {
  return String(backend).toLowerCase() === 'redis' ? 'Redis' : 'MySQL'
}

function listValue(value, fallback) {
  return Array.isArray(value) && value.length ? value : fallback
}

function clockPart(value) {
  return value && value.length >= 16 ? value.slice(11, 16) : ''
}

function toExperimentRun(row) {
  const config = row?.config || {}
  const operations = listValue(config.operations, ['verify', 'rate_limit', 'code_verify'])
  const backends = listValue(config.backends, ['mysql', 'redis'])
  const concurrency = listValue(config.concurrency, concurrencyLevels).map(Number).filter(Number.isFinite)
  const repetitions = Number(config.repetitions) || 2
  const requestsPerLevel = Number(config.requestsPerLevel) || 2000
  const summaryRows = backends.length * operations.length * concurrency.length
  const totalRequests = summaryRows * repetitions * requestsPerLevel
  const startedAt = row?.startedAt || row?.createdAt || ''
  const finishedAt = row?.finishedAt || ''
  const dateKey = (finishedAt || startedAt).slice(0, 10)
  const startTime = clockPart(startedAt)
  const finishTime = clockPart(finishedAt)
  const timeRange = startTime && finishTime && startTime !== finishTime
    ? `${startTime}–${finishTime}`
    : finishTime || startTime || '时间待写入'
  const statusKey = String(row?.status || '').toUpperCase()
  const status = {
    SUCCEEDED: '完成',
    SUCCESS: '完成',
    RUNNING: '运行中',
    QUEUED: '排队中',
    FAILED: '失败',
    CANCELLED: '已取消',
    INTERRUPTED: '已中断'
  }[statusKey] || '状态未知'
  const backendNames = backends.map(backendLabel).sort((left, right) => left === 'Redis' ? -1 : right === 'Redis' ? 1 : left.localeCompare(right))
  return {
    id: row?.runId || 'unknown',
    name: `登录认证阶段 · ${backendNames.join(' vs ')}`,
    meta: `${dateKey || '日期待写入'} · ${timeRange} · ${summaryRows} 条汇总`,
    stages: operations.map(stageLabel).join(' · '),
    concurrency: concurrency.join(' · '),
    requests: `${totalRequests.toLocaleString()} 次`,
    repetitions: `${repetitions} 次 · median`,
    status,
    statusKey: statusKey.toLowerCase(),
    dateKey,
    timeRange,
    startedAt,
    finishedAt
  }
}

function buildActivityHistory(activity) {
  const rows = Array.isArray(activity?.rows) ? activity.rows : []
  const groups = new Map()
  const benchmarkActions = new Set(['启动对比实验', '完成对比实验', '实验失败', '实验中断', '取消实验'])
  for (const row of rows) {
    const action = String(row.action || '')
    if (!benchmarkActions.has(action)) continue
    const match = String(row.summary || '').match(/(run_\d{8}_\d{6}_[a-z0-9]+)/i)
    const runId = match?.[1] || ''
    if (!runId) continue
    const group = groups.get(runId) || { id: runId, startedAt: '', finishedAt: '', status: '运行中', statusKey: 'running' }
    const timestamp = String(row.createdAt || '')
    if (action === '启动对比实验') {
      group.startedAt = timestamp
    } else {
      group.finishedAt = timestamp
      group.status = action === '完成对比实验' ? '完成' : action === '取消实验' ? '已取消' : action === '实验中断' ? '已中断' : '失败'
      group.statusKey = action === '完成对比实验' ? 'succeeded' : action === '取消实验' ? 'cancelled' : action === '实验中断' ? 'interrupted' : 'failed'
    }
    groups.set(runId, group)
  }
  return [...groups.values()]
    .sort((a, b) => String(b.finishedAt || b.startedAt).localeCompare(String(a.finishedAt || a.startedAt)))
    .map(run => {
      const dateKey = (run.finishedAt || run.startedAt).slice(0, 10)
      const startTime = clockPart(run.startedAt)
      const finishTime = clockPart(run.finishedAt)
      const timeRange = startTime && finishTime && startTime !== finishTime
        ? `${startTime}–${finishTime}`
        : finishTime || startTime || '时间待写入'
      return {
        ...run,
        name: '登录认证阶段 · Redis vs MySQL',
        meta: `${dateKey || '日期待写入'} · ${timeRange} · 操作日志索引`,
        stages: 'Token 验证 · 登录限流 · 验证码校验',
        concurrency: '配置见实验批次',
        requests: '结果文件已归档',
        repetitions: '正式汇总见结果文件',
        dateKey,
        timeRange
      }
    })
}

function applyExperimentHistory(historyResult, activityResult) {
  const history = Array.isArray(historyResult?.rows) ? historyResult.rows.map(toExperimentRun) : []
  const fallback = history.length ? history : buildActivityHistory(activityResult)
  if (!fallback.length) return
  liveData.value = { ...liveData.value, recentRuns: fallback }
}

let clockTimer
let metricTimer

function applyLiveResults(result) {
  if (!result?.exists || !Array.isArray(result.rows)) return
  const currentRows = result.rows.filter(row => supportedStages.includes(String(row.operation || row.op || '').toLowerCase()))
  const historicalRateLimitRows = historicalRows.value.filter(row => String(row.operation || row.op || '').toLowerCase() === 'rate_limit')
  if (!currentRows.length && !historicalRateLimitRows.length) return
  const hasCurrentRateLimit = currentRows.some(row => String(row.operation || row.op || '').toLowerCase() === 'rate_limit')
  const candidateRows = hasCurrentRateLimit ? currentRows : [...currentRows, ...historicalRateLimitRows]
  const rowMap = new Map()
  candidateRows.forEach(row => {
    const key = `${row.backend}|${row.operation || row.op}|${row.concurrency}`
    if (!rowMap.has(key)) rowMap.set(key, row)
  })
  const rows = [...rowMap.values()]
  if (!rows.length) return
  liveRows.value = rows
  const focusOperation = rows.some(row => String(row.operation || row.op || '').toLowerCase() === 'rate_limit')
    ? 'rate_limit'
    : rows.some(row => String(row.operation || row.op || '').toLowerCase() === 'verify') ? 'verify' : 'code_verify'
  const stageRows = rows.filter(row => String(row.operation || row.op || '').toLowerCase() === focusOperation)
  const focusConcurrency = Math.max(...stageRows.map(row => Number(row.concurrency)).filter(Boolean), 1000)
  const redisRow = stageRows.find(row => row.backend === 'redis' && Number(row.concurrency) === focusConcurrency)
    || stageRows.find(row => row.backend === 'redis')
  const mysqlRow = stageRows.find(row => row.backend === 'mysql' && Number(row.concurrency) === focusConcurrency)
    || stageRows.find(row => row.backend === 'mysql')
  if (!redisRow && !mysqlRow) return
  const redisQps = Number(redisRow?.qps_median ?? redisRow?.qps ?? metrics.value.redisQps)
  const mysqlQps = Number(mysqlRow?.qps_median ?? mysqlRow?.qps ?? metrics.value.mysqlQps)
  const concurrencyText = [...new Set(rows.map(row => Number(row.concurrency)).filter(Number.isFinite))]
    .sort((left, right) => left - right)
    .join(' · ')
  const redisAhead = redisQps >= mysqlQps
  metrics.value = {
    ...metrics.value,
    hasData: true,
    focusOperation,
    stageLabel: stageLabel(focusOperation),
    ratio: mysqlQps ? Number((redisQps / mysqlQps).toFixed(1)) : metrics.value.ratio,
    qpsWinner: redisAhead ? 'Redis' : 'MySQL'
  }
  const usingRateLimitBaseline = !hasCurrentRateLimit && historicalRateLimitRows.length > 0
  liveData.value = {
    ...overviewPreview,
    live: true,
    title: '登录认证性能实验台',
    lead: '以统一认证入口比较 Redis 与 MySQL 在 Token 验证、登录限流和验证码校验阶段的吞吐与尾延迟',
    dataMode: usingRateLimitBaseline ? 'RATE LIMIT BASELINE' : 'LIVE DATA',
    recentRuns: [{
      id: rows[0]?.run_id || 'latest',
      name: '登录认证阶段 · Redis vs MySQL',
      meta: `${new Set(rows.map(row => row.operation)).size} 个阶段 · ${new Set(rows.map(row => row.concurrency)).size} 档并发 · ${rows.length} 条汇总`,
      stages: 'Token 验证 · 登录限流 · 验证码校验',
      concurrency: concurrencyText || concurrencyLevels.join(' · '),
      requests: '144,000 次',
      repetitions: '2 次 · median',
      status: '完成'
    }]
  }
}

async function refreshLive() {
  try {
    const [result, health, history, activity] = await Promise.all([
      apiGet('/bench/results?includeHistory=true&operation=rate_limit'),
      apiGet('/health/summary'),
      apiGet('/experiments?limit=100').catch(() => null),
      apiGet('/activity?limit=100').catch(() => null)
    ])
    healthState.value = health
    historicalRows.value = Array.isArray(result?.historyRows) ? result.historyRows : []
    applyLiveResults(result)
    applyExperimentHistory(history, activity)
  } catch {
    // Java 尚未启动时保留视觉预览，不让页面变成空白错误页
  }
}

const currentLabel = computed(() => navItems.find(item => item.id === activeView.value)?.label ?? '总览')
const clock = computed(() => {
  const date = now.value
  const pad = value => String(value).padStart(2, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
})

function navigate(view) {
  activeView.value = view
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

onMounted(() => {
  clockTimer = setInterval(() => { now.value = new Date() }, 1000)
  metricTimer = setInterval(() => {
    refreshLive()
  }, 4200)
  refreshLive()
})

onBeforeUnmount(() => {
  clearInterval(clockTimer)
  clearInterval(metricTimer)
})
</script>

<template>
  <AppShell
    :active-view="activeView"
    :current-label="currentLabel"
    :clock="clock"
    :live="liveData.live"
    :nav-items="navItems"
    @navigate="navigate"
    @show-activity="activityOpen = true"
  >
    <OverviewPage
      v-if="activeView === 'overview'"
      :data="liveData"
      :metrics="metrics"
      :clock="clock"
      :health="healthState"
      :result-rows="chartRows"
      @navigate="navigate"
    />
    <LabPage v-else-if="activeView === 'lab'" @navigate="navigate" />
    <ExplorerPage v-else-if="activeView === 'explorer'" />
    <ConsolePage v-else-if="activeView === 'console'" />
    <HealthPage v-else-if="activeView === 'health'" />

  </AppShell>
  <ActivityDrawer :open="activityOpen" @close="activityOpen = false" />
</template>
