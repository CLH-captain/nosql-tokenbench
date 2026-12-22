<script setup>
import { computed } from 'vue'

const props = defineProps({ rows: { type: Array, default: () => [] } })

const stageOrder = ['rate_limit', 'verify', 'code_verify']
const stageRows = computed(() => {
  const available = stageOrder.find(operation => props.rows.some(row => String(row.operation || row.op || '').toLowerCase() === operation))
  return props.rows.filter(row => String(row.operation || row.op || '').toLowerCase() === available)
})
const levels = computed(() => [...new Set(stageRows.value.map(row => Number(row.concurrency)).filter(Boolean))].sort((a, b) => a - b))
const live = computed(() => stageRows.value.length > 0)

function qps(backend, concurrency) {
  const row = stageRows.value.find(item => String(item.backend).toLowerCase() === backend && Number(item.concurrency) === concurrency)
  return Number(row?.qps_median ?? row?.qps ?? 0)
}

const series = computed(() => ({
  redis: levels.value.map(level => qps('redis', level)),
  mysql: levels.value.map(level => qps('mysql', level))
}))

const scaleMax = computed(() => Math.max(...series.value.redis, ...series.value.mysql, 1))
const chartDomain = computed(() => ({ min: 0, max: scaleMax.value * 1.08 }))

function formatQps(value) {
  if (value >= 1000) return `${(value / 1000).toFixed(value >= 10000 ? 0 : 1).replace('.0', '')}k`
  return Math.round(value).toLocaleString()
}

const yTicks = computed(() => [1, .75, .5, .25, 0].map(ratio => ({
  label: formatQps(scaleMax.value * ratio),
  position: (1 - ratio) * 100
})))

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
  <div v-if="live" class="tb-throughput-chart" aria-label="认证阶段吞吐趋势图">
    <div class="tb-throughput-plot">
      <div class="tb-y-axis" aria-hidden="true">
        <span v-for="tick in yTicks" :key="tick.label" :style="{ top: `${tick.position}%` }">{{ tick.label }}</span>
      </div>
      <div class="tb-plot-body">
        <div class="tb-chart-grid" aria-hidden="true">
          <span v-for="tick in yTicks" :key="`grid-${tick.label}`" :style="{ top: `${tick.position}%` }"></span>
        </div>
        <svg viewBox="0 0 650 180" preserveAspectRatio="none" role="img" aria-label="Redis 和 MySQL QPS 随并发变化的折线">
          <path class="tb-redis-line" :d="redisPath" />
          <path class="tb-mysql-line" :d="mysqlPath" />
          <circle class="tb-redis-point" :cx="redisEndpoint.x" :cy="redisEndpoint.y" r="4" />
          <circle class="tb-mysql-point" :cx="mysqlEndpoint.x" :cy="mysqlEndpoint.y" r="4" />
        </svg>
        <div class="tb-chart-labels"><span v-for="level in levels" :key="level">{{ level }}</span></div>
      </div>
    </div>
    <div class="tb-chart-axis-note">
      <span>纵轴：吞吐量（QPS，成功请求/秒）</span>
      <span>横轴：并发 worker 数</span>
      <span>统计口径：formal 样本中位数</span>
    </div>
  </div>
  <div v-else class="tb-chart-empty">完成正式实验后 这里会显示登录限流、Token 验证和验证码校验的真实吞吐趋势</div>
</template>
