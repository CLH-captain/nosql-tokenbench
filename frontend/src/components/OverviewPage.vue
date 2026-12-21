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
        <div class="tb-eyebrow">Latest comparison · {{ data.live ? 'live snapshot' : 'tested baseline' }}</div>
        <h2>{{ data.heroTitle }}</h2>
        <p>{{ data.heroCopy }}</p>
        <div class="tb-hero-meta">
          <div>实验批次<strong>{{ data.batchId }}</strong></div>
          <div>样本<strong>{{ data.sampleText }}</strong></div>
          <div>状态<strong class="tb-success-text">{{ data.statusText }}</strong></div>
        </div>
      </div>

      <div class="tb-hero-metric">
        <div class="tb-metric-kicker">Redis / MySQL · verify QPS</div>
        <div class="tb-metric-number">{{ metrics.ratio.toFixed(1) }}<span>×</span></div>
          <div class="tb-metric-note">
            {{ metrics.qpsWinner }} 读取吞吐更高 ·
            <b>{{ data.dataMode || (data.live ? 'LIVE DATA' : 'BASELINE SNAPSHOT') }}</b> · {{ data.live ? '来自本机结果文件' : '来自已完成正式压测' }}
        </div>
      </div>
    </section>

    <div class="tb-signal-row">
      <div class="tb-signal-label"><i></i> RUNNER READY · {{ data.live ? 'LIVE STREAM' : 'PREVIEW STREAM' }}</div>
      <div class="tb-signal-track"><span></span></div>
      <div class="tb-signal-reading"><span>LOCAL</span><strong>{{ clock }}</strong></div>
    </div>

    <div class="tb-stat-grid">
      <article class="tb-stat tb-stat-redis">
        <div class="tb-stat-label">Redis verify QPS · c{{ metrics.focusConcurrency }}</div>
        <div class="tb-stat-value">{{ metrics.redisQps.toLocaleString() }}</div>
        <div class="tb-comparison"><span><i></i>Redis</span><span><i></i>MySQL {{ metrics.mysqlQps.toLocaleString() }}</span></div>
      </article>
      <article class="tb-stat tb-stat-mysql">
        <div class="tb-stat-label">{{ metrics.p99Winner }} P99 延迟</div>
        <div class="tb-stat-value">{{ metrics.p99.toFixed(1) }} <small>ms</small></div>
        <div class="tb-stat-foot" :class="metrics.p99Delta >= 0 ? 'tb-positive' : 'tb-negative'">{{ p99DeltaLabel(metrics) }}</div>
      </article>
      <article class="tb-stat tb-stat-success">
        <div class="tb-stat-label">错误率</div>
        <div class="tb-stat-value">{{ metrics.errorRate }}</div>
        <div class="tb-stat-foot" :class="metrics.errorRate === '0.00%' ? 'tb-positive' : 'tb-negative'">{{ metrics.errorRate === '0.00%' ? '所有样本均成功' : '存在失败请求' }}</div>
      </article>
      <article class="tb-stat tb-stat-env">
        <div class="tb-stat-label">实验环境</div>
        <div class="tb-stat-value tb-stat-value-small">MySQL 8 · Redis 7</div>
        <div class="tb-stat-foot">Local workstation · {{ health?.status || 'simulation' }}</div>
      </article>
    </div>

    <div class="tb-two-column">
      <section class="tb-panel tb-chart-panel">
        <div class="tb-panel-head">
          <div>
            <h2>读取吞吐趋势</h2>
            <div class="tb-panel-sub">并发提升时的 verify QPS · 中位数</div>
          </div>
          <div class="tb-legend"><span class="tb-legend-redis"><i></i>Redis</span><span class="tb-legend-mysql"><i></i>MySQL</span></div>
        </div>
        <ThroughputChart :rows="resultRows" />
      </section>

      <section class="tb-panel tb-runs-panel">
        <div class="tb-panel-head">
          <div>
            <h2>最近实验</h2>
            <div class="tb-panel-sub">按批次保留原始记录</div>
          </div>
          <button class="tb-quiet-button" type="button" @click="$emit('navigate', 'lab')">查看全部</button>
        </div>
        <div class="tb-run-list">
          <div v-for="run in data.recentRuns" :key="run.id" class="tb-run">
            <div class="tb-run-id">{{ run.id }}</div>
            <div>
              <div class="tb-run-name">{{ run.name }}</div>
              <div class="tb-run-meta">{{ run.meta }}</div>
            </div>
            <span class="tb-status-done">{{ run.status }}</span>
          </div>
        </div>
      </section>
    </div>

    <ComparisonCharts :rows="resultRows" :source-label="data.live ? 'LIVE RESULT' : 'TESTED BASELINE'" />
  </section>
</template>
