<script setup lang="ts">
import { roleNames, roleHints } from '../../utils/m1Roles'
import { onMounted, ref } from 'vue'
import { useAuthStore } from '../../stores/auth'
const auth = useAuthStore()
const loading = ref(false)
const failed = ref(false)
async function reload() {
  if (loading.value) return
  loading.value = true; failed.value = false
  try { await auth.fetchCurrentUser() }
  catch { failed.value = true }
  finally { loading.value = false }
}
onMounted(reload)
</script>
<template>
  <el-card shadow="never">
    <template #header><div class="header"><span>当前账号</span><el-button type="primary" plain :loading="loading" @click="reload">重新查询</el-button></div></template>
    <el-alert v-if="failed" title="个人信息读取失败，请重新查询；下方可能是上次读取的数据。" type="error" :closable="false" />
    <el-skeleton v-if="loading" :rows="4" animated />
    <el-descriptions v-else-if="auth.currentUser" :column="1" border class="details">
      <el-descriptions-item label="账号编号">{{ auth.currentUser.userId }}</el-descriptions-item>
      <el-descriptions-item label="登录账号">{{ auth.currentUser.username }}</el-descriptions-item>
      <el-descriptions-item label="显示名称">{{ auth.currentUser.displayName }}</el-descriptions-item>
      <el-descriptions-item label="角色"><el-tag v-for="role in auth.currentUser.roles" :key="role" class="role">{{ roleNames[role] ?? role }}</el-tag><span v-if="!auth.currentUser.roles.length">暂无业务角色，请联系系统管理员</span></el-descriptions-item>
    </el-descriptions>
    <el-empty v-else description="暂无个人信息" />
    <p v-for="role in auth.currentUser?.roles" :key="role">{{ roleHints[role] }}</p>
    <p>如需修改密码或退出登录，请打开「账号安全」。</p>
    <el-button type="primary" v-if="auth.currentUser?.roles.includes('SYS_ADMIN')" plain @click="$router.push({ path: '/files/upload', query: { returnTo: $route.query.returnTo } })">文件服务测试</el-button>
  </el-card>
</template>
<style scoped>
.header { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
.details { margin-top: 16px; overflow-wrap: anywhere; }.role { margin: 4px; }
p { color: var(--el-text-color-secondary); font-size: 13px; }
</style>
