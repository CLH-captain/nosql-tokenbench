<script setup>
import { computed } from 'vue'

const props = defineProps({ rows: { type: Array, default: () => [] } })

const stageOrder = ['rate_limit', 'verify', 'code_verify']
const stageRows = computed(() => {
  const available = stageOrder.find(operation => props.rows.some(row => String(row.operation || row.op || '').toLowerCase() === operation))
  return props.rows.filter(row => String(row.operation || row.op || '').toLowerCase() === available)
})
const levels = computed(() => {
  return [...new Set(stageRows.value.map(row => Number(row.concurrency)).filter(Boolean))].sort((a, b) => a - b)
})
const live = computed(() => stageRows.value.length > 0)

function qps(backend, concurrency) {
  const row = stageRows.value.find(item => item.backend === backend && Number(item.concurrency) === concurrency)
  return Number(row?.qps_median ?? row?.qps ?? 0)
}

const series = computed(() => ({
  redis: levels.value.map(level => qps('redis', level)),
  mysql: levels.value.map(level => qps('mysql', level))
}))

const chartDomain = computed(() => {
  const values = [...series.value.redis, ...series.value.mysql].filter(value => Number.isFinite(value))
  const min = Math.min(...values, 0)
  const max = Math.max(...values, 1)
  const padding = Math.max((max - min) * 0.08, 1)
  return { min: Math.max(0, min - padding), max: max + padding }
})

function pointsFor(backend) {
  const values = series.value[backend]
  const range = Math.max(chartDomain.value.max - chartDomain.value.min, 1)
  return values.map((value, index) => {
    const x = values.length === 1 ? 0 : (index / (values.length - 1)) * 650
    const y = 160 - ((value - chartDomain.value.min) / range) * 142
    return `${index === 0 ? 'M' : 'L'}${x.toFixed(1)} ${y.toFixed(1)}`
  }).join(' ')
}

function endpointFor(backend) {
  const values = series.value[backend]
  const value = values[values.length - 1] ?? 0
  const range = Math.max(chartDomain.value.max - chartDomain.value.min, 1)
  return { x: 650, y: 160 - ((value - chartDomain.value.min) / range) * 142 }
}

const redisPath = computed(() => pointsFor('redis'))
const mysqlPath = computed(() => pointsFor('mysql'))
const redisEndpoint = computed(() => endpointFor('redis'))
const mysqlEndpoint = computed(() => endpointFor('mysql'))
</script>

<template>
  <div v-if="live" class="tb-throughput-chart" aria-label="Redis 与 MySQL 登录认证阶段吞吐趋势">
    <div class="tb-chart-grid"></div>
    <svg viewBox="0 0 650 180" preserveAspectRatio="none" role="img" aria-hidden="true">
      <path
        class="tb-redis-line"
        :d="redisPath"
      />
      <path
        class="tb-mysql-line"
        :d="mysqlPath"
      />
      <circle class="tb-redis-point" :cx="redisEndpoint.x" :cy="redisEndpoint.y" r="4"></circle>
      <circle class="tb-mysql-point" :cx="mysqlEndpoint.x" :cy="mysqlEndpoint.y" r="4"></circle>
    </svg>
    <div class="tb-chart-labels">
      <span v-for="level in levels" :key="level">{{ level }}</span>
    </div>
  </div>
  <div v-else class="tb-chart-empty">完成正式实验后 这里会显示登录限流 Token 验证和验证码校验的真实吞吐趋势</div>
</template>
