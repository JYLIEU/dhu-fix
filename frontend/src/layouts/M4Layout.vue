<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import NotificationBell from '@/views/notification/NotificationBell.vue'
import { useAuthStore } from '@/stores/auth'
import { formatUserRole } from '@/utils/m4Formatters'

interface MenuItemDef {
  index: string
  label: string
  roles?: string[]
}

interface MenuGroupDef {
  title: string
  items: MenuItemDef[]
}

const route = useRoute()
const authStore = useAuthStore()
const title = computed(() => (route.meta.title as string | undefined) ?? '服务质量与运维管理')
const currentRoles = computed(() => authStore.currentUser?.roles ?? [])

const ALL_ROLES = ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN']
const ADMIN_ROLES = ['LOGISTICS_ADMIN', 'SYS_ADMIN']

const visibleMenuGroups = computed<MenuGroupDef[]>(() => {
  const m1Entry = `/m1?returnTo=${encodeURIComponent(route.fullPath)}`
  const groups: MenuGroupDef[] = [
    {
      title: '日常服务',
      items: [
        { index: '/m2/orders', label: '报修工单', roles: ALL_ROLES },
        { index: '/quality/workbench', label: '验收与评价工作台', roles: ALL_ROLES },
        { index: '/notifications', label: '我的消息中心', roles: ALL_ROLES },
        { index: '/maintenance/tasks', label: '维修任务', roles: ['WORKER'] }
      ]
    },
    {
      title: '运营与监控',
      items: [
        { index: '/statistics/overview', label: '报修服务总览', roles: ADMIN_ROLES },
        { index: '/statistics/workers', label: '维修人员效率排行', roles: ADMIN_ROLES },
        { index: '/statistics/materials', label: '物料成本分析', roles: ADMIN_ROLES },
        { index: '/admin/sla-rules', label: '服务时限标准', roles: ADMIN_ROLES },
        { index: '/admin/sla-events', label: '超时预警与处置', roles: ADMIN_ROLES }
      ]
    },
    {
      title: '系统管理',
      items: [
        { index: '/admin/operation-logs', label: '系统操作日志', roles: ['SYS_ADMIN'] },
        { index: '/admin/performance', label: '接口性能监控', roles: ['SYS_ADMIN'] },
        { index: m1Entry, label: '基础服务' }
      ]
    }
  ]

  return groups
    .map((group) => ({
      title: group.title,
      items: group.items.filter((item) => {
        if (!item.roles || item.roles.length === 0) return authStore.isAuthenticated
        return currentRoles.value.some((role) => item.roles!.includes(role))
      })
    }))
    .filter((group) => group.items.length > 0)
})

const audienceHint = computed(() => {
  if (!authStore.isAuthenticated) {
    return '未登录'
  }
  if (currentRoles.value.length > 0) {
    return `当前身份：${currentRoles.value.map(formatUserRole).join('、')}`
  }
  const roles = (route.meta.roles as string[] | undefined) ?? []
  if (roles.length === 0) return '面向：全体角色'
  return `面向：${roles.map(formatUserRole).join('、')}`
})
</script>

<template>
  <el-container class="m4-layout">
    <el-aside width="230px" class="m4-aside">
      <div class="brand">东华报修 · 服务与运维</div>
      <el-menu :default-active="route.path" router class="m4-menu">
        <el-menu-item-group v-for="group in visibleMenuGroups" :key="group.title" :title="group.title">
          <el-menu-item v-for="item in group.items" :key="item.index" :index="item.index">
            {{ item.label }}
          </el-menu-item>
        </el-menu-item-group>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="m4-header">
        <span class="title">{{ title }}</span>
        <div class="header-right">
          <NotificationBell />
          <el-tag size="small" type="info" effect="plain">{{ audienceHint }}</el-tag>
        </div>
      </el-header>
      <el-main class="m4-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.m4-layout {
  min-height: calc(100vh - 56px);
  background: #f5f7fa;
}
.m4-aside {
  background: #162436;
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
.m4-menu {
  border-right: none;
  background: transparent;
}
.m4-menu :deep(.el-menu-item-group__title) {
  color: #8c9bae;
  font-size: 12px;
  padding-top: 12px;
}
.m4-menu :deep(.el-menu-item) {
  color: #c0c4cc;
}
.m4-menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: #409eff;
}
.m4-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}
.title {
  font-size: 18px;
  font-weight: 600;
}
.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}
.m4-main {
  padding: 20px;
}
</style>
