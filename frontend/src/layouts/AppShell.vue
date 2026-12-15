<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { filterMenus } from './appMenus'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const title = computed(() => (route.meta.title as string | undefined) ?? '东华校园智能报修')
const activeMenu = computed(() => route.path)
const menus = computed(() => filterMenus(auth.currentUser?.roles ?? []))
const roleLabel = computed(() => (auth.currentUser?.roles ?? []).join(' / '))

async function handleLogout() {
  await auth.logout()
  router.push('/login')
}
</script>

<template>
  <el-container class="app-shell">
    <el-aside width="220px" class="app-aside">
      <div class="brand">东华校园智能报修</div>
      <el-menu :default-active="activeMenu" router class="app-menu">
        <el-menu-item-group v-for="group in menus" :key="group.title" :title="group.title">
          <template v-for="item in group.items" :key="item.path">
            <el-sub-menu v-if="item.children" :index="item.path">
              <template #title>{{ item.title }}</template>
              <el-menu-item v-for="child in item.children" :key="child.path" :index="child.path">{{ child.title }}</el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else :index="item.path">{{ item.title }}</el-menu-item>
          </template>
        </el-menu-item-group>
      </el-menu>
    </el-aside>
    <el-container class="content">
      <el-header class="app-header">
        <h1>{{ title }}</h1>
        <div class="user-area">
          <span class="user-name">{{ auth.currentUser?.displayName ?? auth.currentUser?.username }}</span>
          <el-tag v-if="roleLabel" size="small" type="info">{{ roleLabel }}</el-tag>
          <el-button size="small" plain @click="handleLogout">退出登录</el-button>
        </div>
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
.app-menu { border-right: none; background: transparent; }
.app-menu :deep(.el-sub-menu__title), .app-menu :deep(.el-menu-item) { color: #c0c4cc; }
.app-menu :deep(.el-menu-item.is-active) { color: #fff; background: var(--el-color-primary); }
.app-menu :deep(.el-menu-item-group__title) { color: #8a93a6; font-size: 12px; }
.content { min-width: 0; }
.app-header {
  display: flex; align-items: center; justify-content: space-between; gap: 14px;
  background: #fff; border-bottom: 1px solid var(--el-border-color-light);
}
h1 { margin: 0; font-size: 18px; font-weight: 600; color: var(--el-text-color-primary); }
.user-area { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.user-name { font-size: 14px; color: var(--el-text-color-primary); }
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
