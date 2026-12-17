<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { useAuthStore } from '../stores/auth'
import { activeMenuSection, filterMenus } from './appMenus'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const tabs = computed(() => {
  const menus = filterMenus(auth.currentUser?.roles ?? [])
  const m4Group = menus.find((group) => group.title === '验收与统计（M4）')
  return activeMenuSection(m4Group ? [m4Group] : [], route.path)?.tabs ?? []
})

function goTab(path: string) {
  if (route.path === path) return
  void router.push(path)
}
</script>

<template>
  <el-config-provider :locale="zhCn">
    <div class="m4-content">
      <nav v-if="tabs.length > 0" class="m4-nav" aria-label="页面导航">
        <el-button
          v-for="tab in tabs"
          :key="tab.path"
          type="primary"
          :plain="route.path !== tab.path"
          :aria-current="route.path === tab.path ? 'page' : undefined"
          @click="goTab(tab.path)"
        >
          {{ tab.title }}
        </el-button>
      </nav>
      <router-view />
    </div>
  </el-config-provider>
</template>

<style scoped>
.m4-nav { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.m4-nav .el-button { margin-left: 0; }
</style>
