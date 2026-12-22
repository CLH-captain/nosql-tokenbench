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
import { baselineRows, navItems, overviewPreview } from './data/previewData'

const activeView = ref('overview')
const now = ref(new Date())
const activityOpen = ref(false)
const metrics = ref({ ...overviewPreview.metrics })
const liveData = ref({ ...overviewPreview, live: false })
const healthState = ref(null)
const liveRows = ref([])
const chartRows = computed(() => liveRows.value.length ? liveRows.value : baselineRows)
const supportedStages = ['verify', 'rate_limit', 'code_verify']

function stageLabel(operation) {
  return {
    verify: 'Token 验证',
    rate_limit: '登录限流',
    code_verify: '验证码校验'
  }[operation] || operation
}

let clockTimer
let metricTimer

function applyLiveResults(result) {
  if (!result?.exists || !Array.isArray(result.rows) || !result.rows.length) return
  const rows = result.rows.filter(row => supportedStages.includes(String(row.operation || row.op || '').toLowerCase()))
  if (!rows.length) return
  liveRows.value = rows
  const focusOperation = rows.some(row => row.operation === 'rate_limit')
    ? 'rate_limit'
    : rows.some(row => row.operation === 'verify') ? 'verify' : 'code_verify'
  const stageRows = rows.filter(row => String(row.operation || row.op || '').toLowerCase() === focusOperation)
  const focusConcurrency = Math.max(...stageRows.map(row => Number(row.concurrency)).filter(Boolean), 600)
  const redisRow = stageRows.find(row => row.backend === 'redis' && Number(row.concurrency) === focusConcurrency)
    || stageRows.find(row => row.backend === 'redis')
  const mysqlRow = stageRows.find(row => row.backend === 'mysql' && Number(row.concurrency) === focusConcurrency)
    || stageRows.find(row => row.backend === 'mysql')
  if (!redisRow && !mysqlRow) return
  const redisQps = Number(redisRow?.qps_median ?? redisRow?.qps ?? metrics.value.redisQps)
  const mysqlQps = Number(mysqlRow?.qps_median ?? mysqlRow?.qps ?? metrics.value.mysqlQps)
  const redisP99 = Number(redisRow?.p99_ms_median ?? redisRow?.p99_ms ?? metrics.value.redisP99 ?? metrics.value.p99)
  const mysqlP99 = Number(mysqlRow?.p99_ms_median ?? mysqlRow?.p99_ms ?? metrics.value.mysqlP99 ?? metrics.value.p99)
  const redisErrors = Number(redisRow?.error_rate_max ?? redisRow?.error_rate ?? 0)
  const mysqlErrors = Number(mysqlRow?.error_rate_max ?? mysqlRow?.error_rate ?? 0)
  const p99Delta = mysqlP99 ? Number(((mysqlP99 - redisP99) / mysqlP99 * 100).toFixed(1)) : 0
  const redisAhead = redisQps >= mysqlQps
  metrics.value = {
    ...metrics.value,
    hasData: true,
    focusOperation,
    stageLabel: stageLabel(focusOperation),
    focusConcurrency,
    redisQps: Math.round(redisQps),
    mysqlQps: Math.round(mysqlQps),
    redisP99: Number(redisP99.toFixed(2)),
    mysqlP99: Number(mysqlP99.toFixed(2)),
    p99: Number(redisP99.toFixed(2)),
    p99Delta,
    ratio: mysqlQps ? Number((redisQps / mysqlQps).toFixed(1)) : metrics.value.ratio,
    errorRate: `${(Math.max(redisErrors, mysqlErrors) * 100).toFixed(2)}%`,
    p99Winner: redisP99 <= mysqlP99 ? 'Redis' : 'MySQL',
    qpsWinner: redisAhead ? 'Redis' : 'MySQL'
  }
  liveData.value = {
    ...overviewPreview,
    live: true,
    title: '登录认证性能实验台',
    lead: '以统一认证入口比较 Redis 与 MySQL 在 Token 验证、登录限流和验证码校验阶段的吞吐与尾延迟',
    dataMode: 'LIVE DATA',
    heroTitle: '登录认证性能实验台',
    heroCopy: `当前聚焦${stageLabel(focusOperation)}，基于并发 ${focusConcurrency} 的正式汇总比较两种存储后端`,
    sampleText: `${rows.length} 条阶段汇总`,
    statusText: '已接入',
    batchId: rows[0]?.run_id || 'latest',
    recentRuns: [{
      id: rows[0]?.run_id || 'latest',
      name: '登录认证阶段 · Redis vs MySQL',
      meta: `${new Set(rows.map(row => row.operation)).size} 个阶段 · ${new Set(rows.map(row => row.concurrency)).size} 档并发 · ${rows.length} 条汇总`,
      stages: 'Token 验证 · 登录限流 · 验证码校验',
      concurrency: '10 · 50 · 100 · 200 · 400 · 600',
      requests: '144,000 次',
      repetitions: '2 次 · median',
      status: '完成'
    }]
  }
}

async function refreshLive() {
  try {
    const [result, health] = await Promise.all([apiGet('/bench/results'), apiGet('/health/summary')])
    healthState.value = health
    applyLiveResults(result)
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
