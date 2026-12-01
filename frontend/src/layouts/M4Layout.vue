<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import NotificationBell from '@/views/notification/NotificationBell.vue'

const route = useRoute()
const title = computed(() => (route.meta.title as string | undefined) ?? '验收评价与自动化运维')
</script>

<template>
  <el-container class="m4-layout">
    <el-aside width="230px" class="m4-aside">
      <div class="brand">DHU Fix · M4</div>
      <el-menu :default-active="route.path" router class="m4-menu">
        <el-menu-item index="/quality/workbench">验收与评价工作台</el-menu-item>
        <el-menu-item index="/notifications">站内消息中心</el-menu-item>
        <el-menu-item index="/statistics/overview">数据统计看板</el-menu-item>
        <el-menu-item index="/statistics/workers">人员效率排行</el-menu-item>
        <el-menu-item index="/statistics/materials">物料净成本分析</el-menu-item>
        <el-menu-item index="/admin/sla-rules">SLA 规则配置</el-menu-item>
        <el-menu-item index="/admin/sla-events">SLA 超时事件</el-menu-item>
        <el-menu-item index="/admin/operation-logs">AOP 操作审计日志</el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="m4-header">
        <span class="title">{{ title }}</span>
        <div class="header-right">
          <NotificationBell />
          <span class="hint">验收评价与自动化运维（M4）</span>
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
  min-height: 100vh;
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
