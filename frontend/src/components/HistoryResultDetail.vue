<script setup>
import { computed } from 'vue'

const props = defineProps({
  rows: { type: Array, default: () => [] },
  run: { type: Object, default: null }
})

const backendNames = { redis: 'Redis', mysql: 'MySQL' }
const operationNames = {
  create: '会话创建',
  verify: 'Token 验证',
  rate_limit: '登录限流',
  code_verify: '验证码校验'
}

const config = computed(() => props.run?.raw?.config || {})

const operations = computed(() => [...new Set(props.rows
  .map(row => String(row.operation || row.op || '').toLowerCase())
  .filter(Boolean))])

const levels = computed(() => [...new Set(props.rows
  .map(row => Number(row.concurrency))
  .filter(Number.isFinite))].sort((a, b) => a - b))

const focusLevel = computed(() => levels.value[levels.value.length - 1] || 0)

function operationLabel(value) {
  return operationNames[value] || value
}

function number(row, ...keys) {
  for (const key of keys) {
    if (row?.[key] !== undefined && row?.[key] !== null && row?.[key] !== '') {
      const value = Number(row[key])
      if (Number.isFinite(value)) return value
    }
  }
  return 0
}

function format(value, digits = 0) {
  return Number(value || 0).toLocaleString(undefined, { maximumFractionDigits: digits })
}

function percent(value, digits = 1) {
  return `${Number(value || 0).toLocaleString(undefined, { maximumFractionDigits: digits })}%`
}

function rowsForBackend(backend) {
  return props.rows.filter(row => String(row.backend || '').toLowerCase() === backend)
}

function qps(row) {
  return number(row, 'qps_median', 'qps')
}

function p50(row) {
  return number(row, 'p50_ms_median', 'p50_ms')
}

function p95(row) {
  return number(row, 'p95_ms_median', 'p95_ms')
}

function p99(row) {
  return number(row, 'p99_ms_median', 'p99_ms')
}

function rowAt(operation, backend, level = focusLevel.value) {
  return props.rows.find(row => String(row.operation || row.op || '').toLowerCase() === operation
    && String(row.backend || '').toLowerCase() === backend
    && Number(row.concurrency) === Number(level))
}

function average(rows, getter) {
  if (!rows.length) return 0
  return rows.reduce((sum, row) => sum + getter(row), 0) / rows.length
}

function peak(rows, getter) {
  return rows.reduce((max, row) => Math.max(max, getter(row)), 0)
}

function errorRate(row) {
  return number(row, 'error_rate_max', 'error_rate') * 100
}

function renewalRate(row) {
  const direct = row?.renewal_rate_median ?? row?.renewal_rate
  if (direct !== undefined && direct !== '') return Number(direct) * 100
  const requests = number(row, 'renewal_requests_median', 'renewal_requests')
  const success = number(row, 'renewal_success_requests_median', 'renewal_success_requests')
  return requests ? success / requests * 100 : 0
}

function renewalSuccessRate(row) {
  const direct = row?.renewal_success_rate_median
  if (direct !== undefined && direct !== '') return Number(direct) * 100
  const requests = number(row, 'renewal_requests_median', 'renewal_requests')
  const success = number(row, 'renewal_success_requests_median', 'renewal_success_requests')
  return requests ? success / requests * 100 : 0
}

const backendSummary = computed(() => ['redis', 'mysql'].map(backend => {
  const rows = rowsForBackend(backend)
  return {
    backend,
    name: backendNames[backend],
    peakQps: peak(rows, qps),
    averageQps: average(rows, qps),
    averageP99: average(rows, p99),
    averageP50: average(rows, p50),
    averageP95: average(rows, p95),
    errorRate: average(rows, errorRate),
    successRate: Math.max(0, 100 - average(rows, errorRate)),
    renewalRate: average(rows, renewalRate),
    renewalSuccessRate: average(rows, renewalSuccessRate),
    renewalP99: average(rows, row => number(row, 'renewal_p99_ms_median', 'renewal_p99_ms')),
    observationCount: rows.length
  }
}))

const redisSummary = computed(() => backendSummary.value[0] || {})
const mysqlSummary = computed(() => backendSummary.value[1] || {})
const hasRenewal = computed(() => props.rows.some(row => number(row, 'renewal_requests_median', 'renewal_requests') > 0))

const summaryCards = computed(() => [
  {
    label: '吞吐能力',
    caption: '全部阶段与并发档位中的峰值 / 平均 QPS',
    rows: [
      ['Redis 峰值', `${format(redisSummary.value.peakQps, 0)} QPS`],
      ['MySQL 峰值', `${format(mysqlSummary.value.peakQps, 0)} QPS`],
      ['Redis 平均', `${format(redisSummary.value.averageQps, 0)} QPS`],
      ['MySQL 平均', `${format(mysqlSummary.value.averageQps, 0)} QPS`]
    ],
    winner: redisSummary.value.peakQps >= mysqlSummary.value.peakQps ? 'Redis 峰值更高' : 'MySQL 峰值更高'
  },
  {
    label: '尾延迟',
    caption: `全部阶段平均值 · ${focusLevel.value || '—'} 并发为最高档位`,
    rows: [
      ['Redis P50', `${format(redisSummary.value.averageP50, 2)} ms`],
      ['MySQL P50', `${format(mysqlSummary.value.averageP50, 2)} ms`],
      ['Redis P99', `${format(redisSummary.value.averageP99, 2)} ms`],
      ['MySQL P99', `${format(mysqlSummary.value.averageP99, 2)} ms`]
    ],
    winner: redisSummary.value.averageP99 <= mysqlSummary.value.averageP99 ? 'Redis 尾延迟更低' : 'MySQL 尾延迟更低'
  },
  {
    label: '稳定性',
    caption: '正式阶段成功率与误差情况',
    rows: [
      ['Redis 成功率', percent(redisSummary.value.successRate, 2)],
      ['MySQL 成功率', percent(mysqlSummary.value.successRate, 2)],
      ['Redis 错误率', percent(redisSummary.value.errorRate, 2)],
      ['MySQL 错误率', percent(mysqlSummary.value.errorRate, 2)]
    ],
    winner: redisSummary.value.successRate >= mysqlSummary.value.successRate ? 'Redis 稳定性更高' : 'MySQL 稳定性更高'
  },
  {
    label: '会话续期',
    caption: hasRenewal.value ? '滑动 TTL 触发、成功与续期尾延迟' : '本批次未记录续期样本',
    rows: hasRenewal.value
      ? [
          ['Redis 触发率', percent(redisSummary.value.renewalRate)],
          ['MySQL 触发率', percent(mysqlSummary.value.renewalRate)],
          ['Redis 成功率', percent(redisSummary.value.renewalSuccessRate)],
          ['MySQL 成功率', percent(mysqlSummary.value.renewalSuccessRate)]
        ]
      : [['正式观测', `${props.rows.length} 条汇总`], ['Token 池', `${format(config.value.warmupTokens, 0)} 个`], ['重复次数', `${config.value.repetitions || '—'} 次`], ['续期比例', `${format(Number(config.value.renewalRequestRatio || 0) * 100, 0)}%`]],
    winner: hasRenewal.value
      ? (redisSummary.value.renewalSuccessRate >= mysqlSummary.value.renewalSuccessRate ? 'Redis 续期成功率更高' : 'MySQL 续期成功率更高')
      : '无续期样本'
  }
])

const stageRows = computed(() => operations.value.map(operation => {
  const redis = rowAt(operation, 'redis')
  const mysql = rowAt(operation, 'mysql')
  const redisQps = qps(redis)
  const mysqlQps = qps(mysql)
  const redisP99 = p99(redis)
  const mysqlP99 = p99(mysql)
  const ratio = mysqlQps ? redisQps / mysqlQps : 0
  return {
    operation,
    label: operationLabel(operation),
    level: focusLevel.value,
    redisQps,
    mysqlQps,
    redisP99,
    mysqlP99,
    ratio,
    redisSuccess: Math.max(0, 100 - errorRate(redis)),
    mysqlSuccess: Math.max(0, 100 - errorRate(mysql)),
    conclusion: ratio > 1.01 ? 'Redis 吞吐更高' : ratio < .99 ? 'MySQL 吞吐更高' : '吞吐接近'
  }
}))

const durationText = computed(() => {
  const started = Date.parse(String(props.run?.raw?.startedAt || '').replace(' ', 'T'))
  const finished = Date.parse(String(props.run?.raw?.finishedAt || '').replace(' ', 'T'))
  if (!Number.isFinite(started) || !Number.isFinite(finished) || finished < started) return '—'
  const seconds = Math.round((finished - started) / 1000)
  return seconds >= 60 ? `${Math.floor(seconds / 60)} 分 ${seconds % 60} 秒` : `${seconds} 秒`
})
</script>

<template>
  <section class="tb-panel tb-history-detail">
    <div class="tb-panel-head">
      <div>
        <div class="tb-eyebrow">Historical Result / Formal Analysis</div>
        <h2>实验结果详情</h2>
        <div class="tb-panel-sub">{{ run?.runId }} · formal / median · {{ operations.length }} 个认证阶段 · {{ levels.length }} 个并发档位</div>
      </div>
      <span class="tb-source-chip">HISTORICAL RUN</span>
    </div>

    <div class="tb-history-config-strip">
      <span><b>执行时间</b>{{ durationText }}</span>
      <span><b>单档请求</b>{{ format(config.requestsPerLevel, 0) }} 次</span>
      <span><b>正式重复</b>{{ config.repetitions || '—' }} 次</span>
      <span><b>Token 池</b>{{ format(config.warmupTokens, 0) }} 个</span>
      <span><b>续期 / 普通</b>{{ format(Number(config.renewalRequestRatio || 0) * 100, 0) }}% / {{ format((1 - Number(config.renewalRequestRatio || 0)) * 100, 0) }}%</span>
      <span><b>最高并发</b>{{ focusLevel || '—' }}</span>
    </div>

    <div class="tb-history-summary-grid">
      <article v-for="card in summaryCards" :key="card.label" class="tb-history-summary-card">
        <div class="tb-history-summary-head"><h3>{{ card.label }}</h3><span>{{ card.winner }}</span></div>
        <p>{{ card.caption }}</p>
        <div class="tb-history-summary-lines">
          <div v-for="line in card.rows" :key="line[0]"><span>{{ line[0] }}</span><strong>{{ line[1] }}</strong></div>
        </div>
      </article>
    </div>

    <div class="tb-history-stage-table-wrap">
      <div class="tb-history-section-label">认证阶段对比矩阵 <span>以最高并发档位 {{ focusLevel || '—' }} 的 formal / median 结果为代表</span></div>
      <table class="tb-history-stage-table">
        <thead>
          <tr><th>阶段</th><th>Redis QPS</th><th>MySQL QPS</th><th>吞吐倍率</th><th>Redis P99</th><th>MySQL P99</th><th>Redis 成功率</th><th>MySQL 成功率</th><th>结论</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in stageRows" :key="row.operation">
            <td>{{ row.label }}</td>
            <td class="redis-text">{{ format(row.redisQps, 0) }}</td>
            <td class="mysql-text">{{ format(row.mysqlQps, 0) }}</td>
            <td :class="row.ratio >= 1 ? 'redis-text' : 'mysql-text'">{{ row.ratio ? `${row.ratio.toFixed(2)}×` : '—' }}</td>
            <td class="redis-text">{{ format(row.redisP99, 2) }} ms</td>
            <td class="mysql-text">{{ format(row.mysqlP99, 2) }} ms</td>
            <td>{{ percent(row.redisSuccess, 2) }}</td>
            <td>{{ percent(row.mysqlSuccess, 2) }}</td>
            <td><span class="tb-history-conclusion">{{ row.conclusion }}</span></td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>
