<script setup>
import { onMounted, ref } from 'vue'
import { apiGet } from '../api'

const loading = ref(false)
const error = ref('')
const data = ref({ mysql: { tables: [] }, redis: { keys: [] } })

async function refresh() {
  loading.value = true
  error.value = ''
  try { data.value = await apiGet('/explorer/overview?limit=80') } catch (err) { error.value = err.message }
  finally { loading.value = false }
}

onMounted(refresh)
</script>

<template>
  <section class="tb-view tb-real-page">
    <div class="tb-page-head">
      <div><div class="tb-eyebrow">Database Explorer / Live structure</div><h1>数据结构 Explorer</h1><p class="tb-lead">以只读方式展示本次实验使用的 MySQL 表与 Redis Key Redis 查询严格限制在 <code>ntb:v2:</code> 前缀下并隐藏敏感值</p></div>
      <button class="tb-secondary-button" type="button" @click="refresh">{{ loading ? '刷新中…' : '刷新结构' }}</button>
    </div>
    <div v-if="error" class="tb-inline-error">{{ error }}</div>
    <div class="tb-two-column tb-explorer-columns">
      <section class="tb-panel"><div class="tb-panel-head"><div><h2>MySQL · nosql_token_bench</h2><div class="tb-panel-sub">tb_ 表与列定义</div></div><span class="tb-count-chip">{{ data.mysql?.tables?.length || 0 }} tables</span></div>
        <div class="tb-schema-list"><article v-for="table in data.mysql?.tables || []" :key="table.tableName" class="tb-schema-card"><div class="tb-schema-title"><strong>{{ table.tableName }}</strong><span>{{ table.rowCount ?? 0 }} rows</span></div><div class="tb-schema-comment">{{ table.comment || '—' }}</div><div class="tb-column-list"><span v-for="column in table.columns || []" :key="column.columnName"><b>{{ column.columnName }}</b><em>{{ column.dataType }}</em><small>{{ column.columnKey || '' }}</small></span></div></article></div>
      </section>
      <section class="tb-panel"><div class="tb-panel-head"><div><h2>Redis · keyspace</h2><div class="tb-panel-sub">{{ data.redis?.prefix || 'ntb:v2:' }}* · TTL visible</div></div><span class="tb-count-chip">{{ data.redis?.count || 0 }} keys</span></div>
        <div class="tb-key-list">
          <article v-for="row in data.redis?.keys || []" :key="row.key" class="tb-key-card">
            <div class="tb-key-card-head">
              <div class="tb-key-card-name">
                <span>KEY</span>
                <strong :title="row.key">{{ row.key }}</strong>
              </div>
              <b :class="{ 'tb-ttl-never': row.ttlSeconds < 0 }">{{ row.ttlSeconds < 0 ? 'persistent' : `${row.ttlSeconds}s TTL` }}</b>
            </div>
            <div class="tb-key-card-meta"><span>{{ row.category }}</span><span>{{ row.type }}</span><span>TTL {{ row.ttlSeconds < 0 ? '—' : 'enabled' }}</span></div>
          </article>
          <div v-if="!data.redis?.keys?.length && !loading" class="tb-empty">当前前缀下暂无 Key 先在 API Console 创建一条会话</div>
        </div>
      </section>
    </div>
  </section>
</template>
