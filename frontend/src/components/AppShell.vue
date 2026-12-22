<script setup>
defineProps({
  activeView: { type: String, required: true },
  currentLabel: { type: String, required: true },
  clock: { type: String, required: true },
  navItems: { type: Array, required: true },
  live: { type: Boolean, default: false }
})

defineEmits(['navigate', 'show-activity'])
</script>

<template>
  <div class="tb-shell">
    <aside class="tb-sidebar">
      <div>
        <div class="tb-brand">
          <div class="tb-brand-mark"><span></span></div>
          <div>
            <div class="tb-brand-name">TokenBench</div>
            <div class="tb-brand-sub">auth performance lab</div>
          </div>
        </div>

        <div class="tb-nav-label">Workspace</div>
        <nav class="tb-nav" aria-label="工作区导航">
          <button
            v-for="item in navItems"
            :key="item.id"
            class="tb-nav-item"
            :class="{ active: activeView === item.id }"
            type="button"
            @click="$emit('navigate', item.id)"
          >
            <span class="tb-nav-icon" aria-hidden="true">{{ item.icon }}</span>
            <span>{{ item.label }}</span>
            <span class="tb-nav-code">{{ item.code }}</span>
          </button>
        </nav>
      </div>

      <div class="tb-sidebar-bottom">
        <div class="tb-env-row">
          <span>Local workspace</span>
          <span class="tb-env-pill"><i class="tb-dot"></i> Ready</span>
        </div>
        <div class="tb-sidebar-note">
          Vue shell · v2.1 · LIVE DATA
        </div>
      </div>
    </aside>

    <section class="tb-main">
      <header class="tb-topbar">
        <div class="tb-crumb">
          TokenBench <span>/</span> <strong>{{ currentLabel }}</strong>
        </div>

        <div class="tb-top-actions">
          <div class="tb-telemetry">
            <span>{{ live ? 'LOCAL / LIVE RESULT' : 'LOCAL / SIMULATION' }}</span>
            <span class="tb-feed"><i></i> FEED ACTIVE</span>
            <span>{{ clock }}</span>
          </div>
          <span class="tb-preview-pill" :class="live ? 'active' : 'idle'"><i class="tb-dot"></i> {{ live ? 'LIVE RESULT' : 'UI PREVIEW' }}</span>
          <button class="tb-quiet-button" type="button" @click="$emit('show-activity')">
            操作日志 ↗
          </button>
        </div>
      </header>

      <main class="tb-content">
        <slot></slot>
      </main>
    </section>
  </div>
</template>
