<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { apiGet, apiPost } from '../api'
import ComparisonCharts from './ComparisonCharts.vue'

defineEmits(['navigate'])

const backends = ref(['mysql', 'redis'])
const operations = ref(['create', 'verify'])
const concurrency = ref([1, 10, 50, 100, 200, 500])
const requestsPerLevel = ref(2000)
const repetitions = ref(2)
const warmupTokens = ref(1000)
const excludeWarmup = ref(true)
const timeoutMs = ref(10000)
const running = ref(false)
const runId = ref('')
const status = ref(null)
const resultRows = ref([])
const error = ref('')
let timer

const planCount = computed(() => backends.value.length * operations.value.length * concurrency.value.length * repetitions.value)

function toggle(list, value) {
  const index = list.value.indexOf(value)
  if (index >= 0) list.value.splice(index, 1)
  else list.value.push(value)
}

async function startExperiment() {
  error.value = ''
  resultRows.value = []
  if (!backends.value.length || !operations.value.length || !concurrency.value.length) {
    error.value = '至少选择一个后端 一个操作和一个并发档位'
    return
  }
  try {
    const response = await apiPost('/experiments', {
      backends: backends.value,
      operations: operations.value,
      concurrency: concurrency.value,
      requestsPerLevel: Number(requestsPerLevel.value),
      repetitions: Number(repetitions.value),
      warmupTokens: Number(warmupTokens.value),
      excludeWarmup: excludeWarmup.value,
      timeoutMs: Number(timeoutMs.value)
    })
    runId.value = response.runId
    status.value = response
    running.value = true
    poll()
  } catch (err) {
    error.value = err.message
  }
}

async function poll() {
  if (!runId.value) return
  try {
    status.value = await apiGet(`/experiments/${runId.value}`)
    running.value = ['queued', 'running'].includes(String(status.value.status).toLowerCase())
    if (running.value) {
      timer = setTimeout(poll, 900)
    } else if (String(status.value.status).toLowerCase() === 'succeeded') {
      const result = await apiGet(`/experiments/${runId.value}/results`)
      resultRows.value = Array.isArray(result.rows) ? result.rows : []
    }
  } catch (err) {
    error.value = err.message
    running.value = false
  }
}

async function cancelExperiment() {
  if (!runId.value) return
  try {
    status.value = await apiPost(`/experiments/${runId.value}/cancel`)
    running.value = false
  } catch (err) {
    error.value = err.message
  }
}

onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <section class="tb-view tb-real-page">
    <div class="tb-page-head">
      <div>
        <div class="tb-eyebrow">Experiment Lab / Configure</div>
        <h1>配置一场对比实验</h1>
        <p class="tb-lead">把变量写清楚 再让本机 runner 通过同一套 Java API 执行 MySQL 与 Redis 对照 预热记录保留但不进入正式汇总</p>
      </div>
      <div class="tb-page-actions">
        <span class="tb-live-badge"><i></i>{{ running ? 'RUNNING' : 'READY' }}</span>
      </div>
    </div>

    <div class="tb-lab-layout">
      <section class="tb-panel tb-form-panel">
        <div class="tb-panel-head"><div><h2>实验参数</h2><div class="tb-panel-sub">同一链路 · 显式 backend 路由</div></div></div>
        <div class="tb-form-section">
          <label>对照后端</label>
          <div class="tb-choice-row">
            <button v-for="item in ['mysql', 'redis']" :key="item" type="button" class="tb-choice" :class="{ selected: backends.includes(item), redis: item === 'redis' }" @click="toggle(backends, item)">{{ item }}</button>
          </div>
        </div>
        <div class="tb-form-section">
          <label>业务操作</label>
          <div class="tb-choice-row">
            <button v-for="item in ['create', 'verify']" :key="item" type="button" class="tb-choice" :class="{ selected: operations.includes(item) }" @click="toggle(operations, item)">{{ item === 'create' ? '创建会话' : '验签后查询' }}</button>
          </div>
        </div>
        <div class="tb-form-section">
          <label>并发档位</label>
          <div class="tb-choice-row tb-choice-wrap">
            <button v-for="item in [1, 10, 50, 100, 200, 500]" :key="item" type="button" class="tb-choice tb-choice-small" :class="{ selected: concurrency.includes(item) }" @click="toggle(concurrency, item)">{{ item }}</button>
          </div>
        </div>
        <div class="tb-form-grid">
          <label>每档请求数<input v-model.number="requestsPerLevel" type="number" min="1" max="2000000" /></label>
          <label>正式重复次数<input v-model.number="repetitions" type="number" min="1" max="20" /></label>
          <label>预热 Token<input v-model.number="warmupTokens" type="number" min="0" max="100000" /></label>
          <label>请求超时 ms<input v-model.number="timeoutMs" type="number" min="100" max="120000" /></label>
        </div>
        <label class="tb-check-line"><input v-model="excludeWarmup" type="checkbox" /> 预热记录保留，但排除出正式汇总</label>
        <div v-if="error" class="tb-inline-error">{{ error }}</div>
        <div class="tb-form-actions">
          <button class="tb-primary-button" type="button" :disabled="running" @click="startExperiment">{{ running ? '实验运行中…' : '启动真实实验 →' }}</button>
          <button v-if="running" class="tb-secondary-button" type="button" @click="cancelExperiment">取消</button>
        </div>
      </section>

      <aside class="tb-run-plan">
        <div class="tb-eyebrow">Run plan</div>
        <h2>一场完整的对比实验</h2>
        <div class="tb-plan-row"><span>后端</span><strong>{{ backends.join(' + ') || '—' }}</strong></div>
        <div class="tb-plan-row"><span>操作</span><strong>{{ operations.length }} 个</strong></div>
        <div class="tb-plan-row"><span>正式样本</span><strong>{{ planCount.toLocaleString() }} 条</strong></div>
        <div class="tb-plan-row"><span>统计口径</span><strong>formal / median</strong></div>
        <div class="tb-run-note">结果文件 raw / summary / manifest · 默认实验建议先小规模验证</div>
      </aside>
    </div>

    <section v-if="status" class="tb-panel tb-progress-panel">
      <div class="tb-panel-head"><div><h2>当前实验状态</h2><div class="tb-panel-sub">{{ status.runId || runId }}</div></div><span class="tb-status-chip" :class="String(status.status).toLowerCase()">{{ status.status }}</span></div>
      <div class="tb-progress-track"><span :style="{ width: `${status.progress || 0}%` }"></span></div>
      <div class="tb-progress-meta"><span>{{ status.message || '等待状态更新' }}</span><strong>{{ status.progress || 0 }}%</strong></div>
      <div class="tb-path-grid"><span>log</span><code>{{ status.logPath || 'runner 尚未写出日志路径' }}</code><span>status</span><code>{{ status.statusPath || 'runner 尚未写出状态路径' }}</code></div>
    </section>

    <ComparisonCharts
      v-if="resultRows.length && String(status?.status).toLowerCase() === 'succeeded'"
      :rows="resultRows"
      source-label="LATEST RUN"
    />
  </section>
</template>
