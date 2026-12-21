<script setup>
defineProps({
  config: { type: Object, required: true }
})
</script>

<template>
  <section class="tb-view tb-placeholder-view">
    <div class="tb-page-head">
      <div>
        <div class="tb-eyebrow">{{ config.eyebrow }}</div>
        <h1>{{ config.title }}</h1>
        <p class="tb-lead">{{ config.lead }}</p>
      </div>
      <div class="tb-page-actions">
        <span class="tb-coming-badge"><i></i> NEXT IMPLEMENTATION</span>
      </div>
    </div>

    <div class="tb-placeholder-grid">
      <article v-for="card in config.cards" :key="card.label" class="tb-placeholder-card">
        <div class="tb-stat-label">{{ card.label }}</div>
        <div class="tb-placeholder-value">{{ card.value }}</div>
        <div class="tb-stat-foot">{{ card.detail }}</div>
      </article>
    </div>

    <section class="tb-panel tb-placeholder-note">
      <div class="tb-eyebrow">Implementation gate</div>
      <h2>页面结构已确定 业务接口已接入</h2>
      <p>当前页面使用统一的 Vue 工作台壳层和真实接口状态</p>
    </section>
  </section>
</template>
