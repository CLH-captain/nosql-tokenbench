<script setup>
import { computed } from 'vue'

const props = defineProps({ rows: { type: Array, default: () => [] } })

const previewLevels = [1, 10, 50, 100, 200, 500]
const verifyRows = computed(() => props.rows.filter(row => row.operation === 'verify' || row.op === 'verify'))
const levels = computed(() => {
  const values = [...new Set(verifyRows.value.map(row => Number(row.concurrency)).filter(Boolean))].sort((a, b) => a - b)
  return values.length > 1 ? values : previewLevels
})
const live = computed(() => verifyRows.value.length > 0)

function qps(backend, concurrency) {
  const row = verifyRows.value.find(item => item.backend === backend && Number(item.concurrency) === concurrency)
  return Number(row?.qps_median ?? row?.qps ?? 0)
}

function pathFor(backend) {
  if (!live.value) return backend === 'redis'
    ? 'M0 160 C50 153 75 145 105 130 S150 106 190 93 S240 72 280 63 S350 48 390 39 S470 27 520 21 S600 15 650 12'
    : 'M0 164 C50 162 80 159 105 154 S155 143 190 135 S245 121 280 111 S350 100 390 93 S470 78 520 69 S600 61 650 55'
  const values = levels.value.map(level => qps(backend, level))
  const max = Math.max(...values, 1)
  const min = Math.min(...values, 0)
  const range = Math.max(max - min, 1)
  return values.map((value, index) => {
    const x = values.length === 1 ? 0 : (index / (values.length - 1)) * 650
    const y = 160 - ((value - min) / range) * 142
    return `${index === 0 ? 'M' : 'L'}${x.toFixed(1)} ${y.toFixed(1)}`
  }).join(' ')
}

const redisPath = computed(() => pathFor('redis'))
const mysqlPath = computed(() => pathFor('mysql'))
</script>

<template>
  <div class="tb-throughput-chart" :aria-label="live ? 'Redis 与 MySQL 真实读取吞吐趋势' : 'Redis 与 MySQL 读取吞吐趋势预览'">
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
      <circle class="tb-redis-point" cx="650" cy="12" r="4"></circle>
      <circle class="tb-mysql-point" cx="650" cy="55" r="4"></circle>
    </svg>
    <div class="tb-chart-labels">
      <span v-for="level in levels" :key="level">{{ level }}</span>
    </div>
  </div>
</template>
