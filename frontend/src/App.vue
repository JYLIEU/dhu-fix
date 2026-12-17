<script setup lang="ts">
import { useAuthStore } from './stores/auth'
import { useAccountMenu } from './composables/useAccountMenu'
import M4BusinessNavigation from './views/quality/M4BusinessNavigation.vue'
const auth = useAuthStore()
const { busy, command } = useAccountMenu()
</script>

<template>
  <nav v-if="auth.isAuthenticated" class="account-navigation" aria-label="业务及账号导航">
    <M4BusinessNavigation />
    <el-dropdown trigger="click" @command="command">
      <el-button text :disabled="busy" class="user-trigger">{{ auth.currentUser?.username }} ▾</el-button>
      <template #dropdown><el-dropdown-menu>
        <el-dropdown-item command="profile" :disabled="busy">当前登录账号</el-dropdown-item>
        <el-dropdown-item command="security" :disabled="busy">账号安全</el-dropdown-item>
        <el-dropdown-item command="logout" :disabled="busy" divided>退出登录</el-dropdown-item>
      </el-dropdown-menu></template>
    </el-dropdown>
  </nav>
  <router-view />
</template>

<style scoped>
.account-navigation { display: flex; justify-content: flex-end; align-items: center; gap: 16px; min-height: 40px; box-sizing: border-box; padding: 4px 20px; background: #fff; border-bottom: 1px solid var(--el-border-color-light); }
.user-trigger { max-width: min(60vw, 360px); white-space: normal; overflow-wrap: anywhere; height: auto; min-height: 32px; }
</style>

<style>
/* 仅用于辅助说明，独立于表单、状态、警告和错误样式。 */
.page-helper-text {
  font-family: inherit;
  font-size: 13px;
  font-weight: 400;
  color: #909399;
  line-height: 1.6;
  white-space: normal;
  overflow-wrap: anywhere;
  min-width: 0;
}
p.page-helper-text { margin: 10px 0; }
p.page-helper-text:first-child { margin-top: 0; }
p.page-helper-text:last-child { margin-bottom: 0; }
</style>
