<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { apiGet } from '../api'

const props = defineProps({ open: { type: Boolean, default: false } })
const emit = defineEmits(['close'])

const selectedDate = ref('')
const rows = ref([])
const loading = ref(false)
const error = ref('')

const heading = computed(() => selectedDate.value ? `${selectedDate.value} 的操作` : '最近发生的操作')
const rangeLabel = computed(() => selectedDate.value ? '按日期筛选' : '最近 50 条')

async function loadActivities() {
  loading.value = true
  error.value = ''
  try {
    const query = selectedDate.value ? `?date=${encodeURIComponent(selectedDate.value)}` : ''
    const response = await apiGet(`/activity${query}`)
    rows.value = Array.isArray(response.rows) ? response.rows : []
  } catch (err) {
    rows.value = []
    error.value = err.message || '操作日志读取失败'
  } finally {
    loading.value = false
  }
}

function clearDate() {
  selectedDate.value = ''
  loadActivities()
}

function onKeydown(event) {
  if (event.key === 'Escape') emit('close')
}

watch(() => props.open, open => {
  if (open) {
    loadActivities()
    window.addEventListener('keydown', onKeydown)
  } else {
    window.removeEventListener('keydown', onKeydown)
  }
})

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <Transition name="tb-activity">
      <div v-if="open" class="tb-activity-layer" @click.self="emit('close')">
        <aside class="tb-activity-drawer" role="dialog" aria-modal="true" aria-labelledby="activity-title">
          <header class="tb-activity-head">
            <div>
              <div class="tb-eyebrow">Activity / Project log</div>
              <h2 id="activity-title">消息中心</h2>
              <p>只记录有意义的系统操作，不记录页面切换</p>
            </div>
            <button class="tb-drawer-close" type="button" aria-label="关闭操作日志" @click="emit('close')">×</button>
          </header>

          <div class="tb-activity-toolbar">
            <label>
              查看日期
              <input v-model="selectedDate" type="date" @change="loadActivities" />
            </label>
            <button v-if="selectedDate" class="tb-quiet-button" type="button" @click="clearDate">查看最近</button>
          </div>

          <div class="tb-activity-caption">
            <strong>{{ heading }}</strong>
            <span>{{ rangeLabel }}</span>
          </div>

          <div v-if="loading" class="tb-activity-empty">正在读取操作记录</div>
          <div v-else-if="error" class="tb-activity-error">{{ error }}</div>
          <div v-else-if="!rows.length" class="tb-activity-empty">
            <strong>{{ selectedDate ? '当天还没有记录' : '暂时没有操作记录' }}</strong>
            <span>创建会话或启动一次对比实验后，这里会出现新的消息</span>
          </div>
          <ol v-else class="tb-activity-list">
            <li v-for="item in rows" :key="item.id" class="tb-activity-item">
              <div class="tb-activity-time">{{ item.time }}<small>{{ item.date }}</small></div>
              <div class="tb-activity-mark" :class="{ failed: ['FAILED', 'REJECTED', 'INTERRUPTED'].includes(item.result) }"></div>
              <div class="tb-activity-body">
                <div class="tb-activity-title-row">
                  <strong>{{ item.action }}</strong>
                  <span class="tb-activity-status" :class="item.result?.toLowerCase()">{{ item.statusLabel }}</span>
                </div>
                <p>{{ item.summary }}</p>
                <div class="tb-activity-meta">{{ item.backend }} · {{ item.createdAt }}</div>
              </div>
            </li>
          </ol>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>
