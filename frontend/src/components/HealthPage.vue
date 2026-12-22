<script setup>
import { onMounted, ref } from 'vue'
import { apiGet } from '../api'

const data = ref(null)
const error = ref('')
const loading = ref(false)

function detail(item, key) {
  if (item?.error) return item.error
  if (item?.path) return key === 'runner' ? 'runner.py 可执行' : '结果目录可写'
  return item?.response || item?.version || (item?.presentTables != null ? `${item.presentTables}/${item.expectedTables} tables` : 'ready')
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
    <div class="tb-page-head"><div><div class="tb-eyebrow">Health / Local workstation</div><h1>先确认环境 再开始实验</h1><p class="tb-lead">从 Java 服务 数据库连接 数据结构 结果目录与 runner 状态定位本机实验环境</p></div><button class="tb-secondary-button" type="button" @click="refresh">{{ loading ? '检查中…' : '重新检查' }}</button></div>
    <div v-if="error" class="tb-inline-error">{{ error }}</div>
    <section v-if="data" class="tb-panel tb-health-summary"><div class="tb-health-overall"><span class="tb-live-badge" :class="{ danger: data.status !== 'UP' }"><i></i>{{ data.status }}</span><span>检查时间 {{ data.checkedAt }}</span><span>默认后端 {{ data.defaultBackend }}</span></div><div class="tb-health-grid"><article v-for="(item, key) in data.components" :key="key" class="tb-health-card" :class="String(item.status).toLowerCase()"><div><span class="tb-health-dot"></span><strong>{{ key }}</strong></div><b>{{ item.status }}</b><small>{{ item.latencyMs ?? 0 }} ms</small><p>{{ detail(item, key) }}</p></article></div></section>
    <div v-else class="tb-panel tb-empty">尚未取得诊断结果</div>
  </section>
</template>
