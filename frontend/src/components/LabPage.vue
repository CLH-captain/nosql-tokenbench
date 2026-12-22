<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { apiGet, apiPost } from '../api'
import { concurrencyLevels } from '../data/previewData'
import ComparisonCharts from './ComparisonCharts.vue'
import HistoryResultDetail from './HistoryResultDetail.vue'

defineEmits(['navigate'])

const backends = ref(['mysql', 'redis'])
const operations = ref(['verify', 'rate_limit', 'code_verify'])
const concurrency = ref([...concurrencyLevels])
const requestsPerLevel = ref(2000)
const repetitions = ref(2)
const warmupTokens = ref(50000)
const verifyWarmupRequests = ref(5000)
const renewalRequestPercent = ref(80)
const renewalRemainingTtlSeconds = ref(600)
const excludeWarmup = ref(true)
const timeoutMs = ref(10000)
const running = ref(false)
const runId = ref('')
const status = ref(null)
const resultRows = ref([])
const error = ref('')
const historyRows = ref([])
const historyBusy = ref(false)
const historyError = ref('')
const selectedHistoryId = ref('')
const selectedHistoryDate = ref('')
const currentHistoryPage = ref(1)
const historyPageInput = ref(1)
const historyPageSize = 3
let timer

const renewalRequestRatio = computed(() => Math.min(100, Math.max(0, Number(renewalRequestPercent.value) || 0)) / 100)
const ordinaryRequestPercent = computed(() => 100 - renewalRequestRatio.value * 100)
const planCount = computed(() => backends.value.length * operations.value.length * concurrency.value.length * repetitions.value)

function toggle(list, value) {
  const index = list.value.indexOf(value)
  if (index >= 0) list.value.splice(index, 1)
  else list.value.push(value)
}

function formatHistoryTime(value) {
  const text = String(value || '')
  return text ? text.replace('T', ' ').slice(0, 16) : '时间待写入'
}

function historyStatusLabel(value) {
  return {
    succeeded: '完成',
    success: '完成',
    running: '运行中',
    queued: '排队中',
    failed: '失败',
    cancelled: '已取消',
    interrupted: '已中断'
  }[String(value || '').toLowerCase()] || '状态未知'
}

function statusText(value) {
  return historyStatusLabel(value)
}

function normalizeHistoryStatus(row) {
  const value = String(row.status || '').toLowerCase()
  if (value === 'failed' && /中断|interrupted|服务重启|monitor/i.test(String(row.errorMessage || ''))) {
    return 'interrupted'
  }
  return value
}

function operationLabel(value) {
  return {
    verify: 'Token 验证',
    rate_limit: '登录限流',
    code_verify: '验证码校验'
  }[value] || value
}

const historyRuns = computed(() => historyRows.value.map(row => {
  const config = row.config || {}
  const selectedBackends = Array.isArray(config.backends) && config.backends.length ? config.backends : ['mysql', 'redis']
  const selectedOperations = Array.isArray(config.operations) && config.operations.length
    ? config.operations
    : ['verify', 'rate_limit', 'code_verify']
  const selectedConcurrency = Array.isArray(config.concurrency) && config.concurrency.length
    ? config.concurrency.map(Number).filter(Number.isFinite)
    : concurrencyLevels
  const requestsPerLevelValue = Number(config.requestsPerLevel) || 2000
  const repetitionsValue = Number(config.repetitions) || 2
  const summaryCount = selectedBackends.length * selectedOperations.length * selectedConcurrency.length
  const startedAt = formatHistoryTime(row.startedAt || row.createdAt)
  const finishedAt = formatHistoryTime(row.finishedAt)
  const timeRange = finishedAt !== '时间待写入' ? `${startedAt}–${finishedAt}` : startedAt
  const statusKey = normalizeHistoryStatus(row)
  return {
    runId: row.runId,
    statusKey,
    statusText: historyStatusLabel(statusKey),
    timeRange,
    dateKey: (row.finishedAt || row.startedAt || row.createdAt || '').slice(0, 10),
    title: `${selectedBackends.join(' + ')} · ${selectedOperations.map(operationLabel).join(' · ')}`,
    concurrencyText: selectedConcurrency.join(' · '),
    summaryText: `${summaryCount} 条汇总 · ${repetitionsValue} 次重复`,
    requestText: `${(summaryCount * requestsPerLevelValue * repetitionsValue).toLocaleString()} 次正式请求`,
    renewalText: `${Math.round(Number(config.renewalRequestRatio || 0) * 100)}% 续期 · ${Math.round((1 - Number(config.renewalRequestRatio || 0)) * 100)}% 普通`,
    warmupText: `${Number(config.warmupTokens || 0).toLocaleString()} 个 Token 预热 · ${Number(config.verifyWarmupRequests || 0).toLocaleString()} 次验证预热`,
    timeoutText: `超时 ${Number(config.timeoutMs || 10000).toLocaleString()} ms`,
    raw: row
  }
}))

const selectedHistoryRun = computed(() => historyRuns.value.find(item => item.runId === selectedHistoryId.value) || null)
const filteredHistoryRuns = computed(() => selectedHistoryDate.value
  ? historyRuns.value.filter(run => run.dateKey === selectedHistoryDate.value)
  : historyRuns.value)
const totalHistoryPages = computed(() => Math.max(1, Math.ceil(filteredHistoryRuns.value.length / historyPageSize)))
const pagedHistoryRuns = computed(() => {
  const start = (currentHistoryPage.value - 1) * historyPageSize
  return filteredHistoryRuns.value.slice(start, start + historyPageSize)
})

function setHistoryPage(value) {
  const parsed = Number.parseInt(value, 10)
  const next = Number.isFinite(parsed) ? Math.min(Math.max(parsed, 1), totalHistoryPages.value) : 1
  currentHistoryPage.value = next
  historyPageInput.value = next
}

function clearHistoryDate() {
  selectedHistoryDate.value = ''
  setHistoryPage(1)
}

async function loadHistory(restoreActive = false) {
  historyBusy.value = true
  historyError.value = ''
  try {
    const response = await apiGet('/experiments?limit=100')
    historyRows.value = Array.isArray(response.rows) ? response.rows : []
    if (restoreActive && !running.value) {
      const active = historyRuns.value.find(item => ['queued', 'running'].includes(item.statusKey))
      if (active) await resumeRun(active.runId)
    }
  } catch (err) {
    historyError.value = err.message
  } finally {
    historyBusy.value = false
  }
}

async function resumeRun(id) {
  runId.value = id
  selectedHistoryId.value = ''
  status.value = await apiGet(`/experiments/${encodeURIComponent(id)}`)
  running.value = ['queued', 'running'].includes(String(status.value.status).toLowerCase())
  if (running.value) {
    clearTimeout(timer)
    poll()
  }
}

async function viewHistory(run) {
  historyError.value = ''
  selectedHistoryId.value = run.runId
  resultRows.value = []
  try {
    const state = await apiGet(`/experiments/${encodeURIComponent(run.runId)}`)
    runId.value = run.runId
    status.value = state
    running.value = ['queued', 'running'].includes(String(state.status).toLowerCase())
    if (running.value) {
      clearTimeout(timer)
      poll()
      return
    }
    const result = await apiGet(`/experiments/${encodeURIComponent(run.runId)}/results`)
    resultRows.value = Array.isArray(result.rows) ? result.rows : []
  } catch (err) {
    historyError.value = err.message
  }
}

async function startExperiment() {
  error.value = ''
  resultRows.value = []
  selectedHistoryId.value = ''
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
      verifyWarmupRequests: Number(verifyWarmupRequests.value),
      renewalRequestRatio: Number(renewalRequestRatio.value),
      renewalRemainingTtlSeconds: Number(renewalRemainingTtlSeconds.value),
      excludeWarmup: excludeWarmup.value,
      timeoutMs: Number(timeoutMs.value)
    })
    runId.value = response.runId
    status.value = response
    running.value = true
    await loadHistory()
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
      await loadHistory()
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
    await loadHistory()
  } catch (err) {
    error.value = err.message
  }
}

onMounted(() => loadHistory(true))
onBeforeUnmount(() => clearTimeout(timer))

watch(selectedHistoryDate, () => {
  setHistoryPage(1)
  selectedHistoryId.value = ''
  resultRows.value = []
})
watch(totalHistoryPages, total => {
  if (currentHistoryPage.value > total) setHistoryPage(total)
})
</script>

<template>
  <section class="tb-view tb-real-page">
    <div class="tb-page-head">
      <div>
        <div class="tb-eyebrow">Experiment Lab / Configure</div>
        <h1>配置一场对比实验</h1>
        <p class="tb-lead">在统一请求口径下测量 Token 验证 登录限流与验证码校验三个阶段的 MySQL 与 Redis 表现</p>
      </div>
      <div class="tb-page-actions">
        <span class="tb-live-badge"><i></i>{{ running ? 'RUNNING' : 'READY' }}</span>
      </div>
    </div>

    <div class="tb-lab-layout">
      <section class="tb-panel tb-form-panel">
        <div class="tb-panel-head"><div><h2>实验参数</h2><div class="tb-panel-sub">统一请求口径 · 三个认证阶段 · 显式 backend 路由</div></div></div>
        <div class="tb-form-section">
          <label>对照后端</label>
          <div class="tb-choice-row">
            <button v-for="item in ['mysql', 'redis']" :key="item" type="button" class="tb-choice" :class="{ selected: backends.includes(item), redis: item === 'redis' }" @click="toggle(backends, item)">{{ item }}</button>
          </div>
        </div>
        <div class="tb-form-section">
          <label>业务操作</label>
          <div class="tb-choice-row">
            <button v-for="item in ['verify', 'rate_limit', 'code_verify']" :key="item" type="button" class="tb-choice" :class="{ selected: operations.includes(item) }" @click="toggle(operations, item)">{{ item === 'verify' ? 'Token 验证' : item === 'rate_limit' ? '登录限流' : '验证码校验' }}</button>
          </div>
        </div>
        <div class="tb-form-section">
          <label>并发档位</label>
          <div class="tb-choice-row tb-choice-wrap">
            <button v-for="item in concurrencyLevels" :key="item" type="button" class="tb-choice tb-choice-small" :class="{ selected: concurrency.includes(item) }" @click="toggle(concurrency, item)">{{ item }}</button>
          </div>
        </div>
        <div class="tb-form-grid">
          <label>每档请求数<input v-model.number="requestsPerLevel" type="number" min="1" max="2000000" /></label>
          <label>正式重复次数<input v-model.number="repetitions" type="number" min="1" max="20" /></label>
          <label>预热 Token<input v-model.number="warmupTokens" type="number" min="0" max="100000" /></label>
          <label>验证预热请求<input v-model.number="verifyWarmupRequests" type="number" min="0" max="100000" /></label>
          <label>续期池剩余 TTL 秒<input v-model.number="renewalRemainingTtlSeconds" type="number" min="30" max="1440" /></label>
          <label>请求超时 ms<input v-model.number="timeoutMs" type="number" min="100" max="120000" /></label>
          <label>续期请求比例（%）<input v-model.number="renewalRequestPercent" type="number" min="0" max="100" step="5" /><small class="tb-field-help">Token 验证请求中触发滑动续期的比例</small></label>
          <label>普通验证比例（%）<input :value="ordinaryRequestPercent.toFixed(0)" type="number" readonly /><small class="tb-field-help">与续期比例互补 由系统自动计算</small></label>
        </div>
        <label class="tb-check-line"><input v-model="excludeWarmup" type="checkbox" /> Token 创建与验证预热记录保留但排除出正式汇总 验证码每轮恢复固定测试池</label>
        <div v-if="error" class="tb-inline-error">{{ error }}</div>
        <div class="tb-form-actions">
          <button class="tb-primary-button" type="button" :disabled="running" @click="startExperiment">{{ running ? '实验运行中…' : '启动真实实验 →' }}</button>
          <button v-if="running" class="tb-secondary-button" type="button" @click="cancelExperiment">取消</button>
        </div>
      </section>

      <aside class="tb-run-plan">
        <div class="tb-eyebrow">Run plan</div>
        <h2>一场完整的对比实验</h2>
        <p class="tb-run-plan-intro">在同一套 Java 业务接口与数据口径下，分别测量 Redis 与 MySQL 对登录认证阶段的响应能力</p>
        <div class="tb-plan-row"><span>后端</span><strong>{{ backends.join(' + ') || '—' }}</strong></div>
        <div class="tb-plan-row"><span>认证阶段</span><strong>{{ operations.length }} 个</strong></div>
        <div class="tb-plan-row"><span>并发档位</span><strong>{{ concurrency.join(' · ') || '—' }}</strong></div>
        <div class="tb-plan-row"><span>单档请求</span><strong>{{ Number(requestsPerLevel).toLocaleString() }} 次</strong></div>
        <div class="tb-plan-row"><span>正式阶段样本</span><strong>{{ planCount.toLocaleString() }} 条</strong></div>
        <div class="tb-plan-row"><span>正式重复</span><strong>{{ repetitions }} 次 · median</strong></div>
        <div class="tb-plan-row"><span>Token 池</span><strong>{{ Number(warmupTokens).toLocaleString() }} 个</strong></div>
        <div class="tb-plan-row"><span>验证预热</span><strong>{{ Number(verifyWarmupRequests).toLocaleString() }} 次</strong></div>
        <div class="tb-plan-row"><span>空闲 TTL</span><strong>7,200 秒</strong></div>
        <div class="tb-plan-row"><span>绝对生命周期</span><strong>24 小时</strong></div>
        <div class="tb-plan-row"><span>续期阈值</span><strong>20% · ≤ 1,440 秒</strong></div>
        <div class="tb-plan-row"><span>续期请求</span><strong>{{ renewalRequestPercent }}% · 普通 {{ ordinaryRequestPercent.toFixed(0) }}%</strong></div>
        <div class="tb-plan-row"><span>续期池 TTL</span><strong>{{ Number(renewalRemainingTtlSeconds).toLocaleString() }} 秒</strong></div>
        <div class="tb-plan-row"><span>后端调度</span><strong>按重复交替执行</strong></div>
        <div class="tb-plan-row"><span>统计预热</span><strong>{{ excludeWarmup ? '全部排除汇总' : '计入汇总' }}</strong></div>
        <div class="tb-plan-row"><span>统计口径</span><strong>formal / median</strong></div>
      </aside>
    </div>

    <section v-if="status" class="tb-panel tb-progress-panel">
      <div class="tb-panel-head"><div><h2>{{ selectedHistoryId ? '历史实验结果' : '当前实验状态' }}</h2><div class="tb-panel-sub">{{ status.runId || runId }}</div></div><span class="tb-status-chip" :class="String(status.status).toLowerCase()">{{ statusText(status.status) }}</span></div>
      <div class="tb-progress-track"><span :style="{ width: `${status.progress || 0}%` }"></span></div>
      <div class="tb-progress-meta"><span>{{ status.message || '等待状态更新' }}</span><strong>{{ status.progress || 0 }}%</strong></div>
      <div v-if="String(status.status).toLowerCase() === 'succeeded'" class="tb-result-artifacts">
        <div><span>原始测量</span><strong>bench_raw.csv</strong><small>{{ status.rawRows || '—' }} 行记录</small></div>
        <div><span>正式汇总</span><strong>bench_summary.csv</strong><small>{{ status.summaryRows || '—' }} 条汇总</small></div>
        <div><span>复核清单</span><strong>bench_manifest.json</strong><small>机器与口径已记录</small></div>
      </div>
      <div v-else class="tb-result-status"><span>批次状态</span><code>{{ status.message || '等待 runner 状态更新' }}</code><span>批次标识</span><code>{{ status.runId || runId }}</code></div>
    </section>

    <section class="tb-panel tb-history-panel">
      <div class="tb-panel-head">
        <div><h2>历史实验</h2><div class="tb-panel-sub">从实验批次索引加载配置，选择后查看完整指标、阶段矩阵与对比图表</div></div>
        <div class="tb-run-tools">
          <label class="tb-run-date-filter">实验日期<input v-model="selectedHistoryDate" type="date" aria-label="选择历史实验日期" /></label>
          <button v-if="selectedHistoryDate" class="tb-quiet-button" type="button" @click="clearHistoryDate">全部日期</button>
          <button class="tb-quiet-button" type="button" :disabled="historyBusy" @click="loadHistory()">{{ historyBusy ? '加载中…' : '刷新历史' }}</button>
        </div>
      </div>
      <div v-if="historyError" class="tb-inline-error">{{ historyError }}</div>
      <div v-if="pagedHistoryRuns.length" class="tb-history-list">
        <article v-for="run in pagedHistoryRuns" :key="run.runId" class="tb-history-item" :class="{ selected: selectedHistoryId === run.runId }">
          <div class="tb-history-item-head">
            <div>
              <div class="tb-history-run-id">{{ run.runId }}</div>
              <strong>{{ run.title }}</strong>
              <div class="tb-history-meta">{{ run.timeRange }} · {{ run.summaryText }} · {{ run.requestText }}</div>
            </div>
            <div class="tb-history-actions">
              <span class="tb-status-chip" :class="run.statusKey">{{ run.statusText }}</span>
              <button class="tb-quiet-button" type="button" @click="viewHistory(run)">{{ selectedHistoryId === run.runId ? '已加载完整结果' : '查看完整结果' }}</button>
            </div>
          </div>
          <div class="tb-history-facts"><span>并发 {{ run.concurrencyText }}</span><span>{{ run.renewalText }}</span><span>{{ run.warmupText }}</span><span>{{ run.timeoutText }}</span></div>
        </article>
      </div>
      <div v-else class="tb-empty">{{ selectedHistoryDate ? '当天没有已记录的对比实验' : '暂无历史实验批次' }}</div>
      <div v-if="filteredHistoryRuns.length" class="tb-run-pagination">
        <span>第 {{ currentHistoryPage }} / {{ totalHistoryPages }} 页 · 共 {{ filteredHistoryRuns.length }} 场</span>
        <div class="tb-run-page-controls">
          <button class="tb-quiet-button" type="button" :disabled="currentHistoryPage === 1" @click="setHistoryPage(1)">首页</button>
          <button class="tb-quiet-button" type="button" :disabled="currentHistoryPage === 1" @click="setHistoryPage(currentHistoryPage - 1)">上一页</button>
          <label>页码<input v-model="historyPageInput" type="number" min="1" :max="totalHistoryPages" aria-label="输入历史实验页码" @change="setHistoryPage(historyPageInput)" @keyup.enter="setHistoryPage(historyPageInput)" /></label>
          <button class="tb-quiet-button" type="button" :disabled="currentHistoryPage === totalHistoryPages" @click="setHistoryPage(currentHistoryPage + 1)">下一页</button>
          <button class="tb-quiet-button" type="button" :disabled="currentHistoryPage === totalHistoryPages" @click="setHistoryPage(totalHistoryPages)">末页</button>
        </div>
      </div>
    </section>

    <HistoryResultDetail
      v-if="selectedHistoryId && resultRows.length && String(status?.status).toLowerCase() === 'succeeded'"
      :rows="resultRows"
      :run="selectedHistoryRun"
    />

    <ComparisonCharts
      v-if="resultRows.length && String(status?.status).toLowerCase() === 'succeeded'"
      :rows="resultRows"
      :source-label="selectedHistoryId ? 'HISTORICAL RUN' : 'LATEST RUN'"
    />
  </section>
</template>
