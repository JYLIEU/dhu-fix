<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { authenticatedDestination, safeRedirect } from '../router/authGuard'
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const isAdmin = computed(() => auth.currentUser?.roles.includes('SYS_ADMIN') ?? false)
const returnPath = computed(() => {
  const roles = auth.currentUser?.roles ?? []
  const requestedReturn = safeRedirect(router, route.query.returnTo, roles)
  return requestedReturn && /^\/(m2|maintenance|inventory|quality|statistics|notifications|admin\/(sla-rules|sla-events|operation-logs))(\/|\?|#|$)/.test(requestedReturn) ? requestedReturn : authenticatedDestination(router, undefined, roles)
})
</script>

<template>
  <el-container class="m1-shell">
    <el-aside width="220px" class="m1-aside">
      <div class="brand">DHU Fix</div>
      <el-menu :default-active="route.path" router class="m1-menu">
        <el-menu-item index="/account/profile">个人信息</el-menu-item>
        <el-menu-item index="/account/security">账号安全</el-menu-item>
        <el-menu-item v-if="isAdmin" index="/admin/system/directory">字典与人员目录</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container class="content">
      <el-header class="m1-header">
        <h1>{{ route.meta.title }}</h1>
        <router-link class="home-link" :to="returnPath">返回业务工作台</router-link>
      </el-header>
      <el-main class="m1-main"><router-view /></el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.m1-shell { min-height: calc(100vh - 56px); background: #f5f7fa; }
.m1-aside { background: #162436; color: #fff; }
.brand { height: 60px; display: flex; align-items: center; padding: 0 20px; font-size: 16px; font-weight: 600; border-bottom: 1px solid rgba(255,255,255,.12); color: #fff; text-decoration: none; }
.m1-menu { border-right: none; background: transparent; }
.m1-menu :deep(.el-menu-item) { color: #c0c4cc; }
.m1-menu :deep(.el-menu-item.is-active) { color: #fff; background: var(--el-color-primary); }
.content { min-width: 0; }
.m1-header { display: flex; align-items: center; justify-content: space-between; gap: 14px; background: #fff; border-bottom: 1px solid var(--el-border-color-light); }
h1 { margin: 0; font-size: 18px; font-weight: 600; color: var(--el-text-color-primary); }
.home-link { color: var(--el-color-primary); font-size: 13px; flex-shrink: 0; text-decoration: none; }
.m1-main { padding: 20px; min-width: 0; }
.m1-main :deep(.el-card) { --el-card-border-radius: var(--el-border-radius-base); }
.m1-main :deep(.el-dialog) { max-width: calc(100vw - 32px); }
.m1-main :deep(.el-dialog__body) { overflow-wrap: anywhere; }
@media (max-width: 760px) {
  .m1-shell { flex-direction: column; }
  .m1-aside { width: 100% !important; }
  .brand { height: 48px; }
  .m1-menu { display: flex; flex-wrap: wrap; }
  .m1-menu :deep(.el-menu-item) { height: 44px; padding: 0 14px; }
  .m1-main { padding: 12px; }
  .m1-header { padding: 12px; height: auto; min-height: 56px; }
}
</style>
