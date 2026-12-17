<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { activeM1Section, filterMenus } from './appMenus'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const tabs = computed(() => activeM1Section(filterMenus(auth.currentUser?.roles ?? []), route.path)?.tabs ?? [])
</script>

<template>
  <div class="m1-content">
    <nav class="m1-nav" aria-label="页面导航">
      <el-button v-for="tab in tabs" :key="tab.path" type="primary"
        :plain="route.path !== tab.path" :aria-current="route.path === tab.path ? 'page' : undefined"
        @click="router.push(tab.path)">
        {{ tab.title }}
      </el-button>
    </nav>
    <router-view />
  </div>
</template>

<style scoped>
.m1-content :deep(.account-card-header) { display: flex; align-items: center; justify-content: space-between; min-height: 32px; gap: 12px; }
.m1-nav { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.m1-nav .el-button { margin-left: 0; }
.m1-content :deep(.el-button:not(.is-text, .is-link, .is-circle)) {
  height: 32px;
  border-radius: var(--el-border-radius-base);
  font-size: 14px;
  text-decoration: none;
}
</style>
