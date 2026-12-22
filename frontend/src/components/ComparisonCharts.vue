<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  rows: { type: Array, default: () => [] },
  sourceLabel: { type: String, default: 'RESULT' }
})

const selectedOperation = ref('rate_limit')
const selectedLevel = ref(600)

const operations = computed(() => {
  const values = [...new Set(props.rows.map(row => String(row.operation || row.op || '').toLowerCase()))]
  return values.filter(value => ['verify', 'rate_limit', 'code_verify'].includes(value))
})

const levels = computed(() => [...new Set(props.rows.map(row => Number(row.concurrency)).filter(Boolean))].sort((a, b) => a - b))

watch(operations, values => {
  if (!values.includes(selectedOperation.value)) {
    selectedOperation.value = values.includes('rate_limit')
      ? 'rate_limit'
      : values.includes('verify') ? 'verify' : values[0]
  }
}, { immediate: true })

watch(levels, values => {
  if (!values.includes(selectedLevel.value)) selectedLevel.value = values[values.length - 1] || 600
}, { immediate: true })

function rowFor(operation, backend, concurrency) {
  return props.rows.find(row => String(row.operation || row.op || '').toLowerCase() === operation
    && String(row.backend).toLowerCase() === backend
    && Number(row.concurrency) === Number(concurrency))
}

function metric(operation, backend, concurrency, key) {
  const row = rowFor(operation, backend, concurrency)
  return Number(row?.[key] ?? 0)
}

const p99Series = computed(() => ({
  redis: levels.value.map(level => metric(selectedOperation.value, 'redis', level, 'p99_ms_median') || metric(selectedOperation.value, 'redis', level, 'p99_ms')),
  mysql: levels.value.map(level => metric(selectedOperation.value, 'mysql', level, 'p99_ms_median') || metric(selectedOperation.value, 'mysql', level, 'p99_ms'))
}))

const p99Domain = computed(() => {
  const values = [...p99Series.value.redis, ...p99Series.value.mysql].filter(Number.isFinite)
  const max = Math.max(...values, 1)
  return { min: 0, max: max * 1.08 }
})

const p99Ticks = computed(() => [1, .75, .5, .25, 0].map(ratio => ({
  label: `${format(p99Domain.value.max * ratio, 1)} ms`,
  position: (1 - ratio) * 100
})))

function pathFor(values) {
  const range = Math.max(p99Domain.value.max - p99Domain.value.min, 1)
  return values.map((value, index) => {
    const x = values.length <= 1 ? 0 : (index / (values.length - 1)) * 390
    const y = 138 - ((value - p99Domain.value.min) / range) * 118
    return `${index === 0 ? 'M' : 'L'}${x.toFixed(1)} ${y.toFixed(1)}`
  }).join(' ')
}

function endpointFor(values) {
  const value = values[values.length - 1] || 0
  const range = Math.max(p99Domain.value.max - p99Domain.value.min, 1)
  return { x: 390, y: 138 - ((value - p99Domain.value.min) / range) * 118 }
}

const redisP99Path = computed(() => pathFor(p99Series.value.redis))
const mysqlP99Path = computed(() => pathFor(p99Series.value.mysql))
const redisP99End = computed(() => endpointFor(p99Series.value.redis))
const mysqlP99End = computed(() => endpointFor(p99Series.value.mysql))

const ratioRows = computed(() => levels.value.map(level => {
  const redis = metric(selectedOperation.value, 'redis', level, 'qps_median') || metric(selectedOperation.value, 'redis', level, 'qps')
  const mysql = metric(selectedOperation.value, 'mysql', level, 'qps_median') || metric(selectedOperation.value, 'mysql', level, 'qps')
  return { level, redis, mysql, ratio: mysql ? redis / mysql : null }
}))

const ratioMax = computed(() => Math.max(...ratioRows.value.map(item => item.ratio || 0), 1.05))

function ratioWidth(ratio) {
  return `${Math.min(((ratio || 0) / ratioMax.value) * 100, 100)}%`
}

const scenarioBars = computed(() => operations.value.map(operation => ({
  operation,
  label: operationLabel(operation),
  redis: metric(operation, 'redis', selectedLevel.value, 'qps_median') || metric(operation, 'redis', selectedLevel.value, 'qps'),
  mysql: metric(operation, 'mysql', selectedLevel.value, 'qps_median') || metric(operation, 'mysql', selectedLevel.value, 'qps')
})))

const scenarioMax = computed(() => Math.max(...scenarioBars.value.flatMap(item => [item.redis, item.mysql]), 1))

const isRenewalOperation = computed(() => selectedOperation.value === 'verify')

const hasRenewalMetrics = computed(() => {
  if (!isRenewalOperation.value) return false
  return ['redis', 'mysql'].some(backend => {
    const row = rowFor(selectedOperation.value, backend, selectedLevel.value)
    return Number(row?.renewal_requests_median ?? row?.renewal_requests ?? 0) > 0
  })
})

const renewalEmptyMessage = computed(() => {
  if (!isRenewalOperation.value) {
    return `${operationLabel(selectedOperation.value)}阶段不执行会话续期；该阶段的吞吐、P99 尾延迟和后端倍率已在上方图表中展示`
  }
  return '当前 Token 验证结果在该并发档位未记录会话续期样本；请检查续期比例或选择包含续期请求的并发档位'
})

function renewalRow(backend) {
  return rowFor(selectedOperation.value, backend, selectedLevel.value)
}

function renewalRequests(backend) {
  const row = renewalRow(backend)
  return Number(row?.renewal_requests_median ?? row?.renewal_requests ?? 0)
}

function renewalHitRate(backend) {
  const row = renewalRow(backend)
  return Math.max(0, Number(row?.renewal_rate_median ?? row?.renewal_rate ?? 0) * 100)
}

function renewalSuccessRate(backend) {
  const row = renewalRow(backend)
  const direct = row?.renewal_success_rate_median
  if (direct !== undefined && direct !== '') return Math.max(0, Number(direct) * 100)
  const requests = renewalRequests(backend)
  const success = Number(row?.renewal_success_requests_median ?? row?.renewal_success_requests ?? 0)
  return requests ? (success / requests) * 100 : 0
}

function renewalFailureRate(backend) {
  const row = renewalRow(backend)
  const direct = row?.renewal_failure_rate_max
  if (direct !== undefined && direct !== '') return Math.max(0, Number(direct) * 100)
  const requests = renewalRequests(backend)
  const failed = Number(row?.renewal_failed_requests_median ?? row?.renewal_failed_requests ?? 0)
  return requests ? (failed / requests) * 100 : 0
}

function renewalP99(backend) {
  const row = renewalRow(backend)
  return Number(row?.renewal_p99_ms_median ?? row?.renewal_p99_ms ?? 0)
}

function stageRow(backend) {
  return rowFor(selectedOperation.value, backend, selectedLevel.value)
}

function stageQps(backend) {
  const row = stageRow(backend)
  return Number(row?.qps_median ?? row?.qps ?? 0)
}

function stageP99(backend) {
  const row = stageRow(backend)
  return Number(row?.p99_ms_median ?? row?.p99_ms ?? 0)
}

function stageSuccessRate(backend) {
  const row = stageRow(backend)
  const direct = row?.success_rate_median ?? row?.success_rate
  if (direct !== undefined && direct !== '') return Math.max(0, Math.min(100, Number(direct) * 100))
  const errorRate = Math.max(0, Math.min(1, Number(row?.error_rate_max ?? row?.error_rate ?? 0)))
  return (1 - errorRate) * 100
}

const renewalP99Max = computed(() => Math.max(
  renewalP99('redis'), renewalP99('mysql'), 1))

function renewalP99Width(backend) {
  return `${Math.min((renewalP99(backend) / renewalP99Max.value) * 100, 100)}%`
}

function barHeight(value) {
  return `${Math.max((value / scenarioMax.value) * 100, value ? 4 : 0)}%`
}

function format(value, digits = 0) {
  return Number(value || 0).toLocaleString(undefined, { maximumFractionDigits: digits })
}

function winner(redis, mysql) {
  if (redis === mysql) return '持平'
  return redis > mysql ? 'Redis 更高' : 'MySQL 更高'
}

function operationLabel(operation) {
  return {
    verify: 'Token 验证',
    rate_limit: '登录限流',
    code_verify: '验证码校验'
  }[operation] || operation
}
</script>

<template>
  <section class="tb-insight-section">
    <div class="tb-insight-head">
      <div>
        <div class="tb-eyebrow">Authentication Stages / Metrics</div>
        <h2>认证阶段性能分解</h2>
        <p>在统一请求口径下比较 Token 验证、登录限流与验证码校验的吞吐及 P99 尾延迟</p>
      </div>
      <div class="tb-insight-controls">
        <label>业务操作
          <select v-model="selectedOperation">
            <option v-for="operation in operations" :key="operation" :value="operation">{{ operationLabel(operation) }}</option>
          </select>
        </label>
        <label>聚焦并发
          <select v-model="selectedLevel">
            <option v-for="level in levels" :key="level" :value="level">{{ level }}</option>
          </select>
        </label>
      </div>
    </div>

    <div v-if="operations.length" class="tb-insight-grid">
      <article class="tb-panel tb-insight-card">
        <div class="tb-panel-head">
          <div><h3>P99 尾延迟趋势</h3><div class="tb-panel-sub">P99 尾延迟（ms）· 数值越低越优 · {{ operationLabel(selectedOperation) }}</div></div>
          <span class="tb-source-chip">{{ sourceLabel }}</span>
        </div>
        <div class="tb-mini-chart-with-axis">
          <div class="tb-mini-y-axis" aria-hidden="true"><span v-for="tick in p99Ticks" :key="tick.label" :style="{ top: `${tick.position}%` }">{{ tick.label }}</span></div>
          <div class="tb-mini-line-chart">
            <div class="tb-mini-grid"><span v-for="tick in p99Ticks" :key="`mini-grid-${tick.label}`" :style="{ top: `${tick.position}%` }"></span></div>
            <svg viewBox="0 0 390 160" preserveAspectRatio="none" aria-label="Redis 与 MySQL P99 尾延迟随并发变化的折线">
              <path class="tb-redis-line" :d="redisP99Path"></path>
              <path class="tb-mysql-line" :d="mysqlP99Path"></path>
              <circle class="tb-redis-point" :cx="redisP99End.x" :cy="redisP99End.y" r="4"></circle>
              <circle class="tb-mysql-point" :cx="mysqlP99End.x" :cy="mysqlP99End.y" r="4"></circle>
            </svg>
            <div class="tb-chart-labels"><span v-for="level in levels" :key="level">{{ level }}</span></div>
          </div>
        </div>
        <div class="tb-chart-axis-note"><span>纵轴：P99 尾延迟（ms）</span><span>横轴：并发 worker 数</span><span>统计口径：formal 样本中位数</span></div>
        <div class="tb-insight-values"><span><i class="tb-redis-dot"></i>Redis {{ format(metric(selectedOperation, 'redis', selectedLevel, 'p99_ms_median') || metric(selectedOperation, 'redis', selectedLevel, 'p99_ms'), 2) }} ms</span><span><i class="tb-mysql-dot"></i>MySQL {{ format(metric(selectedOperation, 'mysql', selectedLevel, 'p99_ms_median') || metric(selectedOperation, 'mysql', selectedLevel, 'p99_ms'), 2) }} ms</span></div>
      </article>

      <article class="tb-panel tb-insight-card">
        <div class="tb-panel-head">
          <div><h3>吞吐倍率</h3><div class="tb-panel-sub">Redis / MySQL · 1.00× 表示两者同速</div></div>
          <span class="tb-source-chip">{{ selectedOperation.toUpperCase() }}</span>
        </div>
        <div class="tb-ratio-list">
          <div v-for="item in ratioRows" :key="item.level" class="tb-ratio-row">
            <span>{{ item.level }}</span>
            <div class="tb-ratio-track"><i :class="item.ratio >= 1 ? 'redis' : 'mysql'" :style="{ width: ratioWidth(item.ratio) }"></i><b :style="{ left: `${Math.min(100, (1 / ratioMax) * 100)}%` }"></b></div>
            <strong :class="item.ratio >= 1 ? 'tb-ratio-redis' : 'tb-ratio-mysql'">{{ item.ratio ? item.ratio.toFixed(2) : '—' }}×</strong>
          </div>
        </div>
        <div class="tb-ratio-axis"><span>0×</span><span>1.00× 同速基准</span><span>{{ ratioMax.toFixed(1) }}×</span></div>
        <div class="tb-insight-note">纵轴为并发 worker 数，横向长度表示 Redis 相对于 MySQL 的 QPS 倍率；大于 1 表示 Redis 吞吐更高</div>
      </article>

      <article class="tb-panel tb-insight-card">
        <div class="tb-panel-head">
          <div><h3>认证业务场景对比</h3><div class="tb-panel-sub">并发 {{ selectedLevel }} · 吞吐量 QPS · 相同请求口径</div></div>
          <span class="tb-source-chip">SCENARIO</span>
        </div>
        <div class="tb-scene-bars">
          <div v-for="scene in scenarioBars" :key="scene.operation" class="tb-scene-group">
            <div class="tb-scene-title"><strong>{{ scene.label }}</strong><span>{{ winner(scene.redis, scene.mysql) }}</span></div>
            <div class="tb-scene-chart">
              <div class="tb-scene-column"><i class="redis" :style="{ height: barHeight(scene.redis) }"></i><span>Redis</span><b>{{ format(scene.redis) }}</b></div>
              <div class="tb-scene-column"><i class="mysql" :style="{ height: barHeight(scene.mysql) }"></i><span>MySQL</span><b>{{ format(scene.mysql) }}</b></div>
            </div>
          </div>
        </div>
        <div class="tb-chart-axis-note"><span>纵轴：归一化 QPS，高度按本组最大观测值缩放</span><span>横轴：存储后端</span><span>数值：成功请求/秒</span></div>
      </article>

      <article class="tb-panel tb-insight-card tb-renewal-card">
        <div class="tb-panel-head">
          <div><h3>{{ isRenewalOperation ? '会话续期表现' : `${operationLabel(selectedOperation)}阶段表现` }}</h3><div class="tb-panel-sub">{{ isRenewalOperation ? `并发 ${selectedLevel} · 临近空闲 TTL 的 Token · formal / median` : `并发 ${selectedLevel} · 核心吞吐、尾延迟与成功率 · formal / median` }}</div></div>
          <span class="tb-source-chip">{{ isRenewalOperation ? 'SESSION RENEWAL' : 'STAGE METRICS' }}</span>
        </div>
        <div v-if="hasRenewalMetrics" class="tb-renewal-grid">
          <section v-for="backend in ['redis', 'mysql']" :key="backend" class="tb-renewal-backend">
            <div class="tb-renewal-title"><span :class="backend">{{ backend === 'redis' ? 'Redis' : 'MySQL' }}</span><strong>{{ renewalRequests(backend).toLocaleString() }} 个续期样本</strong></div>
            <div class="tb-renewal-metric">
              <span>续期触发率</span><strong>{{ renewalHitRate(backend).toFixed(1) }}%</strong>
              <div class="tb-renewal-track"><i :class="backend" :style="{ width: `${Math.min(renewalHitRate(backend), 100)}%` }"></i></div>
            </div>
            <div class="tb-renewal-metric">
              <span>续期成功率</span><strong>{{ renewalSuccessRate(backend).toFixed(1) }}%</strong>
              <div class="tb-renewal-track"><i :class="backend" :style="{ width: `${Math.min(renewalSuccessRate(backend), 100)}%` }"></i></div>
            </div>
            <div class="tb-renewal-metric">
              <span>续期 P99 尾延迟</span><strong>{{ format(renewalP99(backend), 2) }} ms</strong>
              <div class="tb-renewal-track"><i :class="backend" :style="{ width: renewalP99Width(backend) }"></i></div>
            </div>
            <div class="tb-renewal-foot">续期失败率 {{ renewalFailureRate(backend).toFixed(2) }}%</div>
          </section>
        </div>
        <div v-else-if="!isRenewalOperation" class="tb-renewal-grid">
          <section v-for="backend in ['redis', 'mysql']" :key="backend" class="tb-renewal-backend">
            <div class="tb-renewal-title"><span :class="backend">{{ backend === 'redis' ? 'Redis' : 'MySQL' }}</span><strong>阶段正式汇总</strong></div>
            <div class="tb-renewal-metric"><span>吞吐 QPS</span><strong>{{ format(stageQps(backend), 2) }}</strong></div>
            <div class="tb-renewal-metric"><span>P99 尾延迟</span><strong>{{ format(stageP99(backend), 2) }} ms</strong></div>
            <div class="tb-renewal-metric"><span>成功率</span><strong>{{ stageSuccessRate(backend).toFixed(2) }}%</strong></div>
            <div class="tb-renewal-foot">指标来源：{{ operationLabel(selectedOperation) }} · 并发 {{ selectedLevel }}</div>
          </section>
        </div>
        <div v-else class="tb-insight-empty">{{ renewalEmptyMessage }}</div>
        <div v-if="hasRenewalMetrics" class="tb-chart-axis-note"><span>百分比指标：续期请求 / 全部正式 verify 请求</span><span>延迟单位：ms</span><span>横向长度：相对本卡最大续期 P99</span></div>
      </article>
    </div>
    <div v-else class="tb-insight-empty">完成正式实验后 这里会按阶段展示 Redis 和 MySQL 的真实差异</div>
  </section>
</template>
