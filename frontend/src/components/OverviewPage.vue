<script setup>
import ThroughputChart from './ThroughputChart.vue'
import ComparisonCharts from './ComparisonCharts.vue'

defineProps({
  data: { type: Object, required: true },
  metrics: { type: Object, required: true },
  clock: { type: String, required: true },
  health: { type: Object, default: null },
  resultRows: { type: Array, default: () => [] }
})

defineEmits(['navigate'])

function p99DeltaLabel(metrics) {
  const delta = Number(metrics.p99Delta || 0)
  if (Math.abs(delta) < 0.1) return '与 MySQL 接近'
  return delta > 0 ? `↓ ${delta.toFixed(1)}% vs MySQL` : `↑ ${Math.abs(delta).toFixed(1)}% vs MySQL`
}
</script>

<template>
  <section class="tb-view tb-overview-view">
    <div class="tb-page-head">
      <div>
        <div class="tb-eyebrow">Overview / Local experiment</div>
        <h1>{{ data.title }}</h1>
        <p class="tb-lead">{{ data.lead }}</p>
      </div>
      <div class="tb-page-actions">
        <button class="tb-secondary-button" type="button" @click="$emit('navigate', 'health')">检查环境</button>
        <button class="tb-primary-button" type="button" @click="$emit('navigate', 'lab')">新建实验 →</button>
      </div>
    </div>

    <section class="tb-hero">
      <div class="tb-hero-copy">
        <div class="tb-eyebrow">Latest comparison · {{ data.live ? 'live snapshot' : 'ready state' }}</div>
        <div class="tb-hero-focus">
          <span>当前聚焦阶段</span>
          <strong>{{ metrics.stageLabel || '登录认证阶段' }} <small>· c{{ metrics.focusConcurrency }}</small></strong>
        </div>
        <p class="tb-hero-thesis">以统一认证入口观测内存型 KV 存储与关系型持久化存储在关键阶段的吞吐和尾延迟表现</p>
        <div class="tb-hero-meta">
          <div>实验批次<strong>{{ data.batchId }}</strong></div>
          <div>正式样本<strong>{{ data.sampleText }}</strong></div>
          <div>统计口径<strong>formal · median</strong></div>
          <div>状态<strong class="tb-success-text">{{ data.statusText }}</strong></div>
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
        <div class="tb-stat-label">错误率</div>
        <div class="tb-stat-value">{{ metrics.errorRate }}</div>
        <div class="tb-stat-foot" :class="metrics.errorRate === '0.00%' ? 'tb-positive' : (metrics.hasData ? 'tb-negative' : '')">{{ metrics.errorRate === '0.00%' ? '所有样本均成功' : (metrics.hasData ? '存在失败请求' : '等待结果') }}</div>
      </article>
      <article class="tb-stat tb-stat-env">
        <div class="tb-stat-label">实验环境</div>
        <div class="tb-stat-value tb-stat-value-small">MySQL 8 · Redis 7</div>
        <div class="tb-stat-foot">Local workstation · {{ health?.status || 'simulation' }}</div>
      </article>
    </div>

    <section class="tb-panel tb-runs-panel tb-runs-full">
        <div class="tb-panel-head">
          <div>
            <h2>最近实验</h2>
            <div class="tb-panel-sub">按批次记录配置、样本规模和结果状态</div>
          </div>
          <button class="tb-quiet-button" type="button" @click="$emit('navigate', 'lab')">查看全部</button>
        </div>
        <div v-if="data.recentRuns?.length" class="tb-run-list">
          <div v-for="run in data.recentRuns" :key="run.id" class="tb-run">
            <div class="tb-run-id"><span>RUN ID</span><strong>{{ run.id }}</strong></div>
            <div class="tb-run-main">
              <div class="tb-run-name">{{ run.name }}</div>
              <div class="tb-run-meta">{{ run.meta }}</div>
            </div>
            <div class="tb-run-facts">
              <span><b>阶段</b>{{ run.stages || 'verify · rate_limit · code_verify' }}</span>
              <span><b>并发</b>{{ run.concurrency || '10 · 50 · 100 · 200 · 400 · 600' }}</span>
              <span><b>正式请求</b>{{ run.requests || '144,000' }}</span>
              <span><b>重复</b>{{ run.repetitions || '2 次 · median' }}</span>
            </div>
            <span class="tb-status-done">{{ run.status }}</span>
          </div>
        </div>
        <div v-else class="tb-empty">完成一场实验后 这里会显示本次阶段汇总</div>
    </section>

    <section class="tb-panel tb-chart-panel tb-throughput-panel">
      <div class="tb-panel-head">
        <div>
          <h2>认证阶段吞吐趋势</h2>
          <div class="tb-panel-sub">默认聚焦登录限流 · 吞吐量单位为 QPS · 横轴为并发 worker 数</div>
        </div>
        <div class="tb-legend"><span class="tb-legend-redis"><i></i>Redis · 内存 KV</span><span class="tb-legend-mysql"><i></i>MySQL · 关系型存储</span></div>
      </div>
      <ThroughputChart :rows="resultRows" />
    </section>

    <ComparisonCharts :rows="resultRows" :source-label="data.live ? 'LIVE RESULT' : metrics.hasData ? 'FORMAL RESULT' : 'READY'" />
  </section>
</template>
