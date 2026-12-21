<script setup>
import { ref } from 'vue'
import { apiPost } from '../api'

const backend = ref('redis')
const userId = ref(10001)
const device = ref('web-console')
const scene = ref('login')
const token = ref('')
const code = ref('')
const subjectKey = ref('demo-user')
const route = ref('session/verify')
const response = ref(null)
const error = ref('')
const busy = ref(false)

async function run(path, body) {
  busy.value = true; error.value = ''; response.value = null
  try { response.value = await apiPost(path, body) } catch (err) { error.value = err.message; response.value = err.payload || null }
  finally { busy.value = false }
}

function createSession() { run('/auth/session/create', { backend: backend.value, userId: Number(userId.value), device: device.value }).then(() => { if (response.value?.token) token.value = response.value.token }) }
function verifySession() { run('/auth/session/verify', { backend: backend.value, token: token.value }) }
function revokeSession() { run('/auth/session/revoke', { backend: backend.value, token: token.value }) }
function sendCode() { run('/auth/verification/send', { backend: backend.value, userId: Number(userId.value), scene: scene.value }) }
function verifyCode() { run('/auth/verification/verify', { backend: backend.value, userId: Number(userId.value), scene: scene.value, code: code.value }) }
function checkRate() { run('/auth/rate-limit/check', { backend: backend.value, subjectKey: subjectKey.value, route: route.value, limit: 10, windowSeconds: 60 }) }
</script>

<template>
  <section class="tb-view tb-real-page">
    <div class="tb-page-head"><div><div class="tb-eyebrow">API Console / Live interaction</div><h1>把接口调用变成现场演示</h1><p class="tb-lead">每个动作都走真实业务 API 并把后端标签 TTL 和响应耗时直接放在同一块工作台里</p></div><span class="tb-live-badge"><i></i>LIVE API</span></div>
    <div class="tb-console-layout">
      <section class="tb-panel tb-console-form"><div class="tb-panel-head"><div><h2>Session playground</h2><div class="tb-panel-sub">会话、验证码和固定窗口限流</div></div></div>
        <div class="tb-form-grid"><label>后端<select v-model="backend"><option value="redis">Redis</option><option value="mysql">MySQL</option></select></label><label>用户 ID<input v-model.number="userId" type="number" /></label><label>设备<input v-model="device" /></label><label>验证码场景<input v-model="scene" /></label></div>
        <div class="tb-console-group"><div class="tb-console-label">会话 Token</div><textarea v-model="token" rows="3" placeholder="创建会话后自动填入，或粘贴 Token"></textarea><div class="tb-choice-row"><button class="tb-primary-button" type="button" :disabled="busy" @click="createSession">创建会话</button><button class="tb-secondary-button" type="button" :disabled="busy || !token" @click="verifySession">验签后查询</button><button class="tb-secondary-button" type="button" :disabled="busy || !token" @click="revokeSession">撤销会话</button></div></div>
        <div class="tb-console-group"><div class="tb-console-label">验证码</div><div class="tb-choice-row"><button class="tb-secondary-button" type="button" :disabled="busy" @click="sendCode">发送验证码</button><input v-model="code" class="tb-inline-input" placeholder="输入 6 位验证码" /><button class="tb-secondary-button" type="button" :disabled="busy || !code" @click="verifyCode">校验并消费</button></div></div>
        <div class="tb-console-group"><div class="tb-console-label">限流窗口</div><div class="tb-choice-row"><input v-model="subjectKey" class="tb-inline-input" /><input v-model="route" class="tb-inline-input" /><button class="tb-secondary-button" type="button" :disabled="busy" @click="checkRate">检查一次</button></div></div>
      </section>
      <aside class="tb-panel tb-response-panel"><div class="tb-panel-head"><div><h2>Response</h2><div class="tb-panel-sub">最后一次现场调用</div></div><span v-if="response" class="tb-status-chip succeeded">200 / JSON</span></div><div v-if="error" class="tb-inline-error">{{ error }}</div><pre v-if="response" class="tb-json-view">{{ JSON.stringify(response, null, 2) }}</pre><div v-else class="tb-empty">选择一个动作 响应会显示在这里</div></aside>
    </div>
  </section>
</template>
