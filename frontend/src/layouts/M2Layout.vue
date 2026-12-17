<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { activeSection, filterMenus } from './appMenus'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const section = computed(() => activeSection(filterMenus(auth.currentUser?.roles ?? []), route.path))
const tabs = computed(() => section.value?.tabs ?? [])
// 详情页、编辑页等子页面不在 tabs 中，按路径前缀归入对应一级页面高亮
const activeTab = computed(() => {
  const exact = tabs.value.find((tab) => tab.path === route.path)
  if (exact) return exact.path
  return tabs.value.find((tab) => route.path.startsWith(`${tab.path}/`))?.path ?? route.path
})
</script>

<template>
  <div class="m2-content">
    <nav class="m2-nav" aria-label="页面导航">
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
.m2-nav { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.m2-nav .el-button { margin-left: 0; }
.m2-content :deep(.el-button:not(.is-text, .is-link, .is-circle)) {
  height: 32px;
  border-radius: var(--el-border-radius-base);
  font-size: 14px;
  text-decoration: none;
}
</style>
