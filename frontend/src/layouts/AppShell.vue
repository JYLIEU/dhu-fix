<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { activeSection, filterMenus } from './appMenus'

const route = useRoute()
const auth = useAuthStore()

const title = computed(() => (route.meta.title as string | undefined) ?? '东华校园智能报修')
const menus = computed(() => filterMenus(auth.currentUser?.roles ?? []))
// 侧栏按扁平列表渲染，避免分组包裹造成行间距不一致；M1 入口保留 returnTo 透传
// 含 children 的入口（如「规则与运维」）渲染为可折叠子菜单
const menuItems = computed(() => {
  const seen = new Set<string>()
  const items: Array<{ path: string; title: string; isM1: boolean; children?: Array<{ path: string; title: string }> }> = []
  for (const group of menus.value) {
    const isM1 = group.title.endsWith('（M1）')
    for (const item of group.items) {
      if (item.children?.length) {
        items.push({ path: item.path, title: item.title, isM1, children: item.children.map((child) => ({ path: child.path, title: child.title })) })
        continue
      }
      if (seen.has(item.path)) continue
      seen.add(item.path)
      items.push({ path: item.path, title: item.title, isM1 })
    }
  }
  return items
})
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
        <template v-for="item in menuItems" :key="item.path">
          <el-sub-menu v-if="item.children" :index="`submenu:${item.title}`">
            <template #title>{{ item.title }}</template>
            <el-menu-item v-for="child in item.children" :key="child.path" :index="child.path">
              {{ child.title }}
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="item.path"
            :route="item.isM1 ? { path: item.path, query: { returnTo } } : undefined">
            {{ item.title }}
          </el-menu-item>
        </template>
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
.app-menu :deep(.el-sub-menu__title) { color: #c0c4cc; }
.app-menu :deep(.el-sub-menu__title:hover) { background: #233951; }
.app-menu :deep(.el-sub-menu .el-menu) { background: #162436; }
.app-menu :deep(.el-sub-menu .el-menu-item) { background: #162436; }
.app-menu :deep(.el-sub-menu .el-menu-item:hover) { background: #233951; }
.app-menu :deep(.el-sub-menu .el-menu-item.is-active) { background: var(--el-color-primary); }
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
