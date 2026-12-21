<script setup>
import { onMounted, ref } from 'vue'
import { apiGet } from '../api'

const data = ref(null)
const error = ref('')
const loading = ref(false)

function detail(item) {
  return item?.error || item?.path || item?.response || item?.version || (item?.presentTables != null ? `${item.presentTables}/${item.expectedTables} tables` : 'ready')
}

async function refresh() {
  loading.value = true; error.value = ''
  try { data.value = await apiGet('/health/details') } catch (err) { error.value = err.message }
  finally { loading.value = false }
}

onMounted(refresh)
</script>

<template>
  <section class="tb-view tb-real-page">
    <div class="tb-page-head"><div><div class="tb-eyebrow">Health / Local workstation</div><h1>先确认环境 再开始实验</h1><p class="tb-lead">诊断页把哪里出问题了拆成 Java MySQL Redis schema 结果目录和 runner 六个可定位状态</p></div><button class="tb-secondary-button" type="button" @click="refresh">{{ loading ? '检查中…' : '重新检查' }}</button></div>
    <div v-if="error" class="tb-inline-error">{{ error }}</div>
    <section v-if="data" class="tb-panel tb-health-summary"><div class="tb-health-overall"><span class="tb-live-badge" :class="{ danger: data.status !== 'UP' }"><i></i>{{ data.status }}</span><span>检查时间 {{ data.checkedAt }}</span><span>默认后端 {{ data.defaultBackend }}</span></div><div class="tb-health-grid"><article v-for="(item, key) in data.components" :key="key" class="tb-health-card" :class="String(item.status).toLowerCase()"><div><span class="tb-health-dot"></span><strong>{{ key }}</strong></div><b>{{ item.status }}</b><small>{{ item.latencyMs ?? 0 }} ms</small><p>{{ detail(item) }}</p></article></div><div class="tb-health-details"><span>工作目录</span><code>{{ data.workingDirectory }}</code><span>结果文件</span><code>{{ data.resultPaths?.summary }}</code></div></section>
    <div v-else class="tb-panel tb-empty">尚未取得诊断结果</div>
  </section>
</template>
