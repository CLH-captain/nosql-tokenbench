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
import { navItems, overviewPreview } from './data/previewData'

const activeView = ref('overview')
const now = ref(new Date())
const activityOpen = ref(false)
const metrics = ref({ ...overviewPreview.metrics })
const liveData = ref({ ...overviewPreview, live: false })
const healthState = ref(null)
const liveRows = ref([])

let clockTimer
let metricTimer

function applyLiveResults(result) {
  if (!result?.exists || !Array.isArray(result.rows) || !result.rows.length) return
  liveRows.value = result.rows
  const verifyRedis = result.rows.find(row => row.backend === 'redis' && (row.operation === 'verify' || row.op === 'verify'))
  const verifyMysql = result.rows.find(row => row.backend === 'mysql' && (row.operation === 'verify' || row.op === 'verify'))
  if (!verifyRedis && !verifyMysql) return
  const redisQps = Number(verifyRedis?.qps_median ?? verifyRedis?.qps ?? metrics.value.redisQps)
  const mysqlQps = Number(verifyMysql?.qps_median ?? verifyMysql?.qps ?? metrics.value.mysqlQps)
  const redisP99 = Number(verifyRedis?.p99_ms_median ?? verifyRedis?.p99_ms ?? metrics.value.redisP99 ?? metrics.value.p99)
  const mysqlP99 = Number(verifyMysql?.p99_ms_median ?? verifyMysql?.p99_ms ?? metrics.value.mysqlP99 ?? metrics.value.p99)
  const redisErrors = Number(verifyRedis?.error_rate_max ?? verifyRedis?.error_rate ?? 0)
  const mysqlErrors = Number(verifyMysql?.error_rate_max ?? verifyMysql?.error_rate ?? 0)
  const p99Delta = mysqlP99 ? Number(((mysqlP99 - redisP99) / mysqlP99 * 100).toFixed(1)) : 0
  const redisAhead = redisQps >= mysqlQps
  metrics.value = {
    ...metrics.value,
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
    lead: '数字来自本机真实实验结果；原始记录与正式汇总分层保留，可从实验控制台继续复现',
    heroTitle: `${redisAhead ? 'Redis' : 'MySQL'} 在当前读取链路上更快`,
    heroCopy: `当前展示 ${result.source === 'summary' ? '正式汇总' : '原始记录'}，两种后端使用同一套验签后查询链路，差异来自实际存储路径`,
    sampleText: `${result.rows.length} 条记录`,
    statusText: '已接入',
    batchId: result.rows[0]?.run_id || 'latest'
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

function pulsePreviewMetrics() {
  if (liveData.value.live) return
  const redisQps = 18200 + Math.round(Math.random() * 520)
  metrics.value = {
    ...metrics.value,
    redisQps,
    redisP99: Number((4.5 + Math.random() * 0.7).toFixed(1)),
    ratio: Number((redisQps / metrics.value.mysqlQps).toFixed(1))
  }
}

onMounted(() => {
  clockTimer = setInterval(() => { now.value = new Date() }, 1000)
  metricTimer = setInterval(() => {
    pulsePreviewMetrics()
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
      :result-rows="liveRows"
      @navigate="navigate"
    />
    <LabPage v-else-if="activeView === 'lab'" @navigate="navigate" />
    <ExplorerPage v-else-if="activeView === 'explorer'" />
    <ConsolePage v-else-if="activeView === 'console'" />
    <HealthPage v-else-if="activeView === 'health'" />

  </AppShell>
  <ActivityDrawer :open="activityOpen" @close="activityOpen = false" />
</template>
