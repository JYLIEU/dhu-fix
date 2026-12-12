<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => (route.meta.title as string | undefined) ?? '报修工单与智能调度')
</script>

<template>
  <el-container class="m2-layout">
    <el-aside width="220px" class="m2-aside">
      <div class="brand">DHU Fix · M2</div>
      <el-menu :default-active="route.path" router class="m2-menu">
        <el-menu-item index="/m2/orders">我的工单</el-menu-item>
        <el-menu-item index="/m2/orders/create">在线报修</el-menu-item>
        <el-menu-item index="/m2/review">工单审核</el-menu-item>
        <el-menu-item index="/m2/dispatch">调度中心</el-menu-item>
        <el-menu-item index="/m2/claim">抢单大厅</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="m2-header">
        <span class="title">{{ title }}</span>
        <span class="hint">报修工单与智能调度模块（M2）</span>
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
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}

.m2-header .title {
  font-size: 18px;
  font-weight: 600;
}

.m2-header .hint {
  color: #909399;
  font-size: 13px;
}

.m2-main {
  padding: 20px;
}
</style>
