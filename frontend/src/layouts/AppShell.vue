<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { activeSection, filterMenus } from './appMenus'

const route = useRoute()
const auth = useAuthStore()

const title = computed(() => (route.meta.title as string | undefined) ?? '东华校园智能报修')
const menus = computed(() => filterMenus(auth.currentUser?.roles ?? []))
// 详情页/工作台等子页面用 meta.sectionTab 指定归属的一级入口，保证侧栏高亮不丢
const activeMenu = computed(() => {
  const anchored = (route.meta.sectionTab as string | undefined) ?? route.path
  return activeSection(menus.value, anchored)?.path ?? anchored
})
const returnTo = computed(() => route.matched.some(record => record.path === '/m1')
  ? route.query.returnTo : route.fullPath)
</script>

<template>
  <el-container class="app-shell">
    <el-aside width="220px" class="app-aside">
      <div class="brand">东华校园智能报修</div>
      <el-menu :default-active="activeMenu" router class="app-menu">
        <el-menu-item-group v-for="group in menus" :key="group.title" :title="group.title">
          <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path"
            :route="item.tabs && group.title.endsWith('（M1）') ? { path: item.path, query: { returnTo } } : undefined">
            {{ item.title }}
          </el-menu-item>
        </el-menu-item-group>
      </el-menu>
    </el-aside>
    <el-container class="content">
      <el-header class="app-header">
        <h1>{{ title }}</h1>
      </el-header>
      <el-main class="app-main"><router-view /></el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.app-shell { min-height: calc(100vh - 56px); background: #f5f7fa; }
.app-aside { background: #162436; color: #fff; }
.brand {
  height: 60px; display: flex; align-items: center; padding: 0 20px;
  font-size: 16px; font-weight: 600; color: #fff; white-space: nowrap;
  border-bottom: 1px solid rgba(255, 255, 255, .12);
}
.app-menu { border-right: none; --el-menu-bg-color: #162436; --el-menu-hover-bg-color: #233951; --el-menu-text-color: #c0c4cc; }
.app-menu :deep(.el-menu-item.is-active) { color: #fff; background: var(--el-color-primary); }
.app-menu :deep(.el-menu-item-group__title) { color: #8a93a6; font-size: 12px; }
.content { min-width: 0; }
.app-header {
  display: flex; align-items: center; justify-content: space-between; gap: 14px;
  background: #fff; border-bottom: 1px solid var(--el-border-color-light);
}
h1 { margin: 0; font-size: 18px; font-weight: 600; color: var(--el-text-color-primary); }
.app-main { padding: 20px; min-width: 0; }
.app-main :deep(.el-card) { --el-card-border-radius: var(--el-border-radius-base); }
.app-main :deep(.el-dialog) { max-width: calc(100vw - 32px); }
.app-main :deep(.el-dialog__body) { overflow-wrap: anywhere; }
@media (max-width: 760px) {
  .app-shell { flex-direction: column; }
  .app-aside { width: 100% !important; }
  .brand { height: 48px; }
  .app-menu { display: flex; flex-wrap: wrap; }
  .app-menu :deep(.el-menu-item) { height: 44px; padding: 0 14px; }
  .app-menu :deep(.el-menu-item-group__title) { display: none; }
  .app-main { padding: 12px; }
  .app-header { padding: 12px; height: auto; min-height: 56px; }
}
</style>
