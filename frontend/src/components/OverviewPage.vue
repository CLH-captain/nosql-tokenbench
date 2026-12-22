<script setup>
import { computed, ref, toRefs, watch } from 'vue'
import ThroughputChart from './ThroughputChart.vue'
import ComparisonCharts from './ComparisonCharts.vue'

const props = defineProps({
  data: { type: Object, required: true },
  metrics: { type: Object, required: true },
  clock: { type: String, required: true },
  health: { type: Object, default: null },
  resultRows: { type: Array, default: () => [] }
})

const { data, metrics, clock, health, resultRows } = toRefs(props)
const selectedRunDate = ref('')
const currentRunPage = ref(1)
const pageInput = ref(1)
const pageSize = 3

const experimentRuns = computed(() => Array.isArray(data.value.recentRuns) ? data.value.recentRuns : [])
const filteredRuns = computed(() => selectedRunDate.value
  ? experimentRuns.value.filter(run => run.dateKey === selectedRunDate.value)
  : experimentRuns.value)
const totalRunPages = computed(() => Math.max(1, Math.ceil(filteredRuns.value.length / pageSize)))
const pagedRuns = computed(() => {
  const start = (currentRunPage.value - 1) * pageSize
  return filteredRuns.value.slice(start, start + pageSize)
})

function setRunPage(value) {
  const parsed = Number.parseInt(value, 10)
  const next = Number.isFinite(parsed) ? Math.min(Math.max(parsed, 1), totalRunPages.value) : 1
  currentRunPage.value = next
  pageInput.value = next
}

function clearRunDate() {
  selectedRunDate.value = ''
  setRunPage(1)
}

watch(selectedRunDate, () => setRunPage(1))
watch(totalRunPages, total => {
  if (currentRunPage.value > total) setRunPage(total)
})

defineEmits(['navigate'])

function p99DeltaLabel(metrics) {
  const delta = Number(metrics.p99Delta || 0)
  if (Math.abs(delta) < 0.1) return '与 MySQL 接近'
  return delta > 0 ? `↓ ${delta.toFixed(1)}% vs MySQL` : `↑ ${Math.abs(delta).toFixed(1)}% vs MySQL`
}

function successRate(metrics) {
  if (!metrics.hasData) return '—'
  const error = Number.parseFloat(String(metrics.errorRate || '0').replace('%', ''))
  return `${Math.max(0, 100 - (Number.isFinite(error) ? error : 0)).toFixed(2)}%`
}
</script>

<template>
  <section class="tb-view tb-overview-view">
    <section class="tb-hero">
      <div class="tb-hero-copy">
        <div class="tb-eyebrow">Overview / Local experiment</div>
        <h1 class="tb-hero-title">{{ data.title }}</h1>
        <p class="tb-hero-lead">{{ data.lead }}</p>
        <div class="tb-hero-actions">
          <button class="tb-secondary-button" type="button" @click="$emit('navigate', 'health')">检查环境</button>
          <button class="tb-primary-button" type="button" @click="$emit('navigate', 'lab')">新建实验 →</button>
        </div>
      </div>

      <div class="tb-hero-metric">
        <div class="tb-metric-kicker">Redis / MySQL · {{ metrics.stageLabel || '认证阶段' }} QPS</div>
        <div class="tb-metric-number">{{ metrics.hasData ? metrics.ratio.toFixed(1) : '—' }}<span v-if="metrics.hasData">×</span></div>
          <div class="tb-metric-note">
            {{ metrics.hasData ? `${metrics.qpsWinner} 吞吐更高` : '等待正式实验结果' }} ·
            <b>{{ data.dataMode || (data.live ? 'LIVE DATA' : 'READY') }}</b> · {{ data.live ? '来自本机结果文件' : (metrics.hasData ? '来自正式阶段汇总' : '等待新实验') }}
        </div>
      </div>
    </section>

    <div class="tb-signal-row">
      <div class="tb-signal-label"><i></i> RUNNER READY · {{ data.live ? 'LIVE STREAM' : 'AWAITING FORMAL RUN' }}</div>
      <div class="tb-signal-track"><span></span></div>
      <div class="tb-signal-reading"><span>LOCAL</span><strong>{{ clock }}</strong></div>
    </div>

    <div class="tb-stat-grid">
      <article class="tb-stat tb-stat-redis">
        <div class="tb-stat-label">{{ metrics.stageLabel || '认证阶段' }} · c{{ metrics.focusConcurrency }}</div>
        <div class="tb-stat-value">{{ metrics.hasData ? metrics.redisQps.toLocaleString() : '—' }}</div>
        <div class="tb-comparison"><span><i></i>Redis</span><span><i></i>MySQL {{ metrics.hasData ? metrics.mysqlQps.toLocaleString() : '—' }}</span></div>
      </article>
      <article class="tb-stat tb-stat-mysql">
        <div class="tb-stat-label">{{ metrics.p99Winner }} P99 延迟</div>
        <div class="tb-stat-value">{{ metrics.hasData ? metrics.p99.toFixed(1) : '—' }} <small v-if="metrics.hasData">ms</small></div>
        <div class="tb-stat-foot" :class="metrics.hasData ? (metrics.p99Delta >= 0 ? 'tb-positive' : 'tb-negative') : ''">{{ metrics.hasData ? p99DeltaLabel(metrics) : '等待结果' }}</div>
      </article>
      <article class="tb-stat tb-stat-success">
        <div class="tb-stat-label">成功率</div>
        <div class="tb-stat-value">{{ successRate(metrics) }}</div>
        <div class="tb-stat-foot" :class="successRate(metrics) === '100.00%' ? 'tb-positive' : (metrics.hasData ? 'tb-negative' : '')">{{ successRate(metrics) === '100.00%' ? '所有样本均成功' : (metrics.hasData ? '存在失败请求' : '等待结果') }}</div>
        <div v-if="metrics.renewalVisible" class="tb-stat-foot tb-renewal-summary">续期触发 {{ metrics.renewalRate.toFixed(1) }}% · 成功 {{ metrics.renewalSuccessRate.toFixed(1) }}%</div>
      </article>
      <article class="tb-stat tb-stat-env">
        <div class="tb-stat-label">实验环境</div>
        <div class="tb-stat-value tb-stat-value-small">MySQL 8 · Redis 7</div>
        <div class="tb-stat-foot">Local workstation · {{ health?.status || 'simulation' }}</div>
      </article>
    </div>

    <section class="tb-panel tb-runs-panel tb-runs-full">
      <div class="tb-panel-head tb-run-panel-head">
        <div>
          <h2>最近实验</h2>
          <div class="tb-panel-sub">按日期查看真实批次、执行时间和结果状态</div>
        </div>
        <div class="tb-run-tools">
          <label class="tb-run-date-filter">实验日期<input v-model="selectedRunDate" type="date" aria-label="选择实验日期" /></label>
          <button v-if="selectedRunDate" class="tb-quiet-button" type="button" @click="clearRunDate">全部日期</button>
          <button class="tb-quiet-button" type="button" @click="$emit('navigate', 'lab')">查看全部</button>
        </div>
      </div>
      <div v-if="pagedRuns.length" class="tb-run-list">
        <div v-for="run in pagedRuns" :key="run.id" class="tb-run">
          <div class="tb-run-id"><span>RUN ID</span><strong>{{ run.id }}</strong></div>
          <div class="tb-run-main">
            <div class="tb-run-name">{{ run.name }}</div>
            <div class="tb-run-meta">{{ run.meta }}</div>
          </div>
          <div class="tb-run-facts">
            <span><b>日期</b>{{ run.dateKey || '—' }}</span>
            <span><b>时间</b>{{ run.timeRange || '—' }}</span>
            <span><b>阶段</b>{{ run.stages || 'Token 验证 · 登录限流 · 验证码校验' }}</span>
            <span><b>并发</b>{{ run.concurrency || '—' }}</span>
            <span><b>正式请求</b>{{ run.requests || '—' }}</span>
            <span><b>重复</b>{{ run.repetitions || '—' }}</span>
          </div>
          <span class="tb-status-done" :class="{ 'tb-status-failed': run.statusKey === 'failed' || run.statusKey === 'cancelled' }">{{ run.status }}</span>
        </div>
      </div>
      <div v-else class="tb-empty">{{ selectedRunDate ? '当天没有已记录的对比实验' : '完成一场实验后 这里会显示本次阶段汇总' }}</div>
      <div v-if="filteredRuns.length" class="tb-run-pagination">
        <span>第 {{ currentRunPage }} / {{ totalRunPages }} 页 · 共 {{ filteredRuns.length }} 场</span>
        <div class="tb-run-page-controls">
          <button class="tb-quiet-button" type="button" :disabled="currentRunPage === 1" @click="setRunPage(1)">首页</button>
          <button class="tb-quiet-button" type="button" :disabled="currentRunPage === 1" @click="setRunPage(currentRunPage - 1)">上一页</button>
          <label>页码<input v-model="pageInput" type="number" min="1" :max="totalRunPages" aria-label="输入页码" @change="setRunPage(pageInput)" @keyup.enter="setRunPage(pageInput)" /></label>
          <button class="tb-quiet-button" type="button" :disabled="currentRunPage === totalRunPages" @click="setRunPage(currentRunPage + 1)">下一页</button>
          <button class="tb-quiet-button" type="button" :disabled="currentRunPage === totalRunPages" @click="setRunPage(totalRunPages)">末页</button>
        </div>
      </div>
    </section>

    <section class="tb-panel tb-chart-panel tb-throughput-panel">
      <div class="tb-panel-head">
        <div>
          <h2>认证阶段吞吐趋势</h2>
        </div>
        <div class="tb-legend"><span class="tb-legend-redis"><i></i>Redis · 内存 KV</span><span class="tb-legend-mysql"><i></i>MySQL · 关系型存储</span></div>
      </div>
      <ThroughputChart :rows="resultRows" />
    </section>

    <ComparisonCharts :rows="resultRows" :source-label="data.live ? 'LIVE RESULT' : metrics.hasData ? 'FORMAL RESULT' : 'READY'" />
  </section>
</template>
