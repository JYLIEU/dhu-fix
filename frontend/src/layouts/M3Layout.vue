<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => (route.meta.title as string | undefined) ?? '维修与物料库存')
</script>

<template>
  <el-container class="m3-layout">
    <el-aside width="220px" class="m3-aside">
      <div class="brand">DHU Fix · M3</div>
      <el-menu :default-active="route.path" router class="m3-menu">
        <el-menu-item index="/maintenance/tasks">维修任务</el-menu-item>
        <el-menu-item index="/inventory/materials">物料目录</el-menu-item>
        <el-menu-item index="/inventory/requests">领用与库存</el-menu-item>
        <el-menu-item index="/inventory/stock">入库与流水</el-menu-item>
        <el-menu-item index="/quality/workbench">验收与评价</el-menu-item>
        <el-menu-item :index="'/m1?returnTo=' + encodeURIComponent(route.fullPath)">基础服务</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="m3-header">
        <span class="title">{{ title }}</span>
        <span class="hint">维修执行与物料库存模块（M3）</span>
      </el-header>
      <el-main class="m3-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.m3-layout {
  min-height: calc(100vh - 56px);
  background: #f5f7fa;
}

.m3-aside {
  background: #1f2d3d;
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

.m3-menu {
  border-right: none;
  background: transparent;
}

.m3-menu :deep(.el-menu-item) {
  color: #c0c4cc;
}

.m3-menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: #409eff;
}

.m3-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}

.m3-header .title {
  font-size: 18px;
  font-weight: 600;
}

.m3-header .hint {
  color: #909399;
  font-size: 13px;
}

.m3-main {
  padding: 20px;
}
</style>
