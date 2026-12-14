<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { authenticatedDestination, safeRedirect } from '../router/authGuard'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const title = computed(() => (route.meta.title as string | undefined) ?? '报修工单与智能调度')
const currentRoles = computed(() => auth.currentUser?.roles ?? [])

const ADMIN_ROLES = ['LOGISTICS_ADMIN', 'SYS_ADMIN']

interface MenuItemDef {
  index: string
  label: string
  roles?: string[]
}

const menuItems = computed<MenuItemDef[]>(() => [
  { index: '/m2/orders', label: '我的工单' },
  { index: '/m2/orders/create', label: '在线报修' },
  { index: '/m2/review', label: '工单审核', roles: ADMIN_ROLES },
  // 调度中心仅管理员可见（派单/转派/策略配置）；抢单大厅仅维修人员可见（先到先得）。
  { index: '/m2/dispatch', label: '调度中心', roles: ADMIN_ROLES },
  { index: '/m2/claim', label: '抢单大厅', roles: ['WORKER'] }
])

const visibleMenuItems = computed(() =>
  menuItems.value.filter((item) => !item.roles || item.roles.some((role) => currentRoles.value.includes(role)))
)

// 与 M1Layout 保持一致的回跳口径：returnTo 合法则回来源页，否则按角色回工作台首页。
const returnPath = computed(() => {
  const roles = currentRoles.value
  const requestedReturn = safeRedirect(router, route.query.returnTo, roles)
  return requestedReturn && /^\/(m2|maintenance|inventory|quality|statistics|notifications|admin\/(sla-rules|sla-events|operation-logs|performance)|account)(\/|\?|#|$)/.test(requestedReturn)
    ? requestedReturn
    : authenticatedDestination(router, undefined, roles)
})
</script>

<template>
  <el-container class="m2-layout">
    <el-aside width="220px" class="m2-aside">
      <div class="brand">DHU Fix · M2</div>
      <el-menu :default-active="route.path" router class="m2-menu">
        <el-menu-item v-for="item in visibleMenuItems" :key="item.index" :index="item.index">
          {{ item.label }}
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="m2-header">
        <span class="title">{{ title }}</span>
        <div class="header-right">
          <span class="hint">报修工单与智能调度模块（M2）</span>
          <router-link class="home-link" :to="returnPath">返回工作台</router-link>
        </div>
      </el-header>
      <el-main class="m2-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.m2-layout {
  min-height: 100vh;
  background: #f5f7fa;
}

.m2-aside {
  background: #17233d;
  color: #fff;
}

.brand {
  height: 60px;
  display: flex;
  align-items: center;
  padding: 0 20px;
  font-size: 16px;
  font-weight: 600;
  color: #fff;
  border-bottom: 1px solid rgba(255, 255, 255, 0.12);
}

.m2-menu {
  border-right: none;
  background: transparent;
}

.m2-menu :deep(.el-menu-item) {
  color: #c0c4cc;
}

.m2-menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: #315efb;
}

.m2-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}

.m2-header .title {
  font-size: 18px;
  font-weight: 600;
}

.m2-header .header-right {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.m2-header .hint {
  color: #909399;
  font-size: 13px;
}

.home-link {
  color: var(--el-color-primary);
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
}

.m2-main {
  padding: 20px;
}

@media (max-width: 760px) {
  .m2-layout {
    flex-direction: column;
  }
  .m2-aside {
    width: 100% !important;
  }
  .brand {
    height: 48px;
  }
  .m2-menu {
    display: flex;
    flex-wrap: wrap;
  }
  .m2-menu :deep(.el-menu-item) {
    height: 44px;
    padding: 0 14px;
  }
  .m2-header {
    padding: 12px;
    height: auto;
    min-height: 56px;
  }
  .m2-header .hint {
    display: none;
  }
}
</style>
