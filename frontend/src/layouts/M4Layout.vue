<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import NotificationBell from '@/views/notification/NotificationBell.vue'
import { formatUserRole } from '@/utils/m4Formatters'

const route = useRoute()
const title = computed(() => (route.meta.title as string | undefined) ?? '服务质量与运维管理')

const audienceHint = computed(() => {
  const roles = (route.meta.roles as string[] | undefined) ?? []
  if (roles.length === 0) return '面向：全体角色'
  if (roles.includes('REPORTER') && roles.includes('WORKER')) return '面向：全体角色'
  if (roles.length === 1 && roles[0] === 'SYS_ADMIN') return '面向：仅系统管理员'
  if (roles.includes('LOGISTICS_ADMIN') && roles.includes('SYS_ADMIN')) return '面向：后勤及系统管理员'
  return `面向：${roles.map(formatUserRole).join('、')}`
})
</script>

<template>
  <el-container class="m4-layout">
    <el-aside width="230px" class="m4-aside">
      <div class="brand">东华报修 · 服务与运维</div>
      <el-menu :default-active="route.path" router class="m4-menu">
        <el-menu-item-group title="日常服务">
          <el-menu-item index="/quality/workbench">验收与评价工作台</el-menu-item>
          <el-menu-item index="/notifications">我的消息中心</el-menu-item>
          <el-menu-item index="/maintenance/tasks">维修任务</el-menu-item>
        </el-menu-item-group>
        <el-menu-item-group title="运营与监控">
          <el-menu-item index="/statistics/overview">报修服务总览</el-menu-item>
          <el-menu-item index="/statistics/workers">维修人员效率排行</el-menu-item>
          <el-menu-item index="/statistics/materials">物料成本分析</el-menu-item>
          <el-menu-item index="/admin/sla-rules">服务时限标准</el-menu-item>
          <el-menu-item index="/admin/sla-events">超时预警与处置</el-menu-item>
        </el-menu-item-group>
        <el-menu-item-group title="系统管理">
          <el-menu-item index="/admin/operation-logs">系统操作日志</el-menu-item>
          <el-menu-item :index="'/m1?returnTo=' + encodeURIComponent(route.fullPath)">基础服务</el-menu-item>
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
.hint {
  color: #909399;
  font-size: 13px;
}
.m4-main {
  padding: 20px;
}
</style>
