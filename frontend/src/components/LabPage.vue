<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { apiGet, apiPost } from '../api'
import ComparisonCharts from './ComparisonCharts.vue'

defineEmits(['navigate'])

const backends = ref(['mysql', 'redis'])
const operations = ref(['verify', 'rate_limit', 'code_verify'])
const concurrency = ref([10, 50, 100, 200, 400, 600, 800, 1000])
const requestsPerLevel = ref(2000)
const repetitions = ref(2)
const warmupTokens = ref(50000)
const verifyWarmupRequests = ref(5000)
const renewalRequestRatio = ref(0.80)
const renewalRemainingTtlSeconds = ref(600)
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
      verifyWarmupRequests: Number(verifyWarmupRequests.value),
      renewalRequestRatio: Number(renewalRequestRatio.value),
      renewalRemainingTtlSeconds: Number(renewalRemainingTtlSeconds.value),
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
            <button v-for="item in [10, 50, 100, 200, 400, 600, 800, 1000]" :key="item" type="button" class="tb-choice tb-choice-small" :class="{ selected: concurrency.includes(item) }" @click="toggle(concurrency, item)">{{ item }}</button>
          </div>
        </div>
        <div class="tb-form-grid">
          <label>每档请求数<input v-model.number="requestsPerLevel" type="number" min="1" max="2000000" /></label>
          <label>正式重复次数<input v-model.number="repetitions" type="number" min="1" max="20" /></label>
          <label>预热 Token<input v-model.number="warmupTokens" type="number" min="0" max="100000" /></label>
          <label>验证预热请求<input v-model.number="verifyWarmupRequests" type="number" min="0" max="100000" /></label>
          <label>续期池剩余 TTL 秒<input v-model.number="renewalRemainingTtlSeconds" type="number" min="30" max="1440" /></label>
          <label>请求超时 ms<input v-model.number="timeoutMs" type="number" min="100" max="120000" /></label>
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
        <div class="tb-plan-row"><span>续期请求</span><strong>80% · 每 5 个取 4 个</strong></div>
        <div class="tb-plan-row"><span>续期池 TTL</span><strong>{{ Number(renewalRemainingTtlSeconds).toLocaleString() }} 秒</strong></div>
        <div class="tb-plan-row"><span>后端调度</span><strong>按重复交替执行</strong></div>
        <div class="tb-plan-row"><span>统计预热</span><strong>{{ excludeWarmup ? '全部排除汇总' : '计入汇总' }}</strong></div>
        <div class="tb-plan-row"><span>统计口径</span><strong>formal / median</strong></div>
        <div class="tb-run-note">验证码固定测试池只重置使用状态和 TTL · Session 创建只用于预热 · 正式结果同时保留 raw / summary / manifest，便于复核每个阶段的原始测量与汇总口径</div>
      </aside>
    </div>

    <section v-if="status" class="tb-panel tb-progress-panel">
      <div class="tb-panel-head"><div><h2>当前实验状态</h2><div class="tb-panel-sub">{{ status.runId || runId }}</div></div><span class="tb-status-chip" :class="String(status.status).toLowerCase()">{{ status.status }}</span></div>
      <div class="tb-progress-track"><span :style="{ width: `${status.progress || 0}%` }"></span></div>
      <div class="tb-progress-meta"><span>{{ status.message || '等待状态更新' }}</span><strong>{{ status.progress || 0 }}%</strong></div>
      <div v-if="String(status.status).toLowerCase() === 'succeeded'" class="tb-result-artifacts">
        <div><span>原始测量</span><strong>bench_raw.csv</strong><small>{{ status.rawRows || '—' }} 行记录</small></div>
        <div><span>正式汇总</span><strong>bench_summary.csv</strong><small>{{ status.summaryRows || '—' }} 条汇总</small></div>
        <div><span>复核清单</span><strong>bench_manifest.json</strong><small>机器与口径已记录</small></div>
      </div>
      <div v-else class="tb-result-status"><span>批次状态</span><code>{{ status.message || '等待 runner 状态更新' }}</code><span>批次标识</span><code>{{ status.runId || runId }}</code></div>
    </section>

    <ComparisonCharts
      v-if="resultRows.length && String(status?.status).toLowerCase() === 'succeeded'"
      :rows="resultRows"
      source-label="LATEST RUN"
    />
  </section>
</template>
