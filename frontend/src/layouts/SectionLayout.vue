<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { activeSection, filterMenus } from './appMenus'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
// 详情页、编辑页等子页面通过 meta.sectionTab 声明归属的一级页面
const anchor = computed(() => route.meta.sectionTab as string | undefined)
const section = computed(() => activeSection(filterMenus(auth.currentUser?.roles ?? []), anchor.value ?? route.path))
const tabs = computed(() => section.value?.tabs ?? [])
const activeTab = computed(() => {
  if (anchor.value) return anchor.value
  const exact = tabs.value.find((tab) => tab.path === route.path)
  if (exact) return exact.path
  return tabs.value.find((tab) => route.path.startsWith(`${tab.path}/`))?.path ?? route.path
})
</script>

<template>
  <div class="section-content">
    <nav v-if="tabs.length > 1" class="section-nav" aria-label="页面导航">
      <el-button v-for="tab in tabs" :key="tab.path" type="primary"
        :plain="activeTab !== tab.path" :aria-current="activeTab === tab.path ? 'page' : undefined"
        @click="router.push(tab.path)">
        {{ tab.title }}
      </el-button>
    </nav>
    <router-view />
  </div>
</template>

<style scoped>
.section-nav { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.section-nav .el-button { margin-left: 0; }
.section-content :deep(.el-button:not(.is-text, .is-link, .is-circle)) {
  height: 32px;
  border-radius: var(--el-border-radius-base);
  font-size: 14px;
  text-decoration: none;
}
</style>
