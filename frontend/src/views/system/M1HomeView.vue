<script setup lang="ts">
import { computed } from 'vue'
import { useAuthStore } from '../../stores/auth'
const auth = useAuthStore()
const entries = computed(() => [
  { title: '个人信息', detail: '查看当前账号和服务端授予的角色。', path: '/account/profile' },
  { title: '账号安全', detail: '修改密码或退出当前账号。', path: '/account/security' },
  { title: '图片上传', detail: '上传私有图片；本地预览不代表授权读取。', path: '/files/upload' },
  ...(auth.currentUser?.roles.includes('SYS_ADMIN') ? [{ title: '字典与人员目录', detail: '维护位置、故障类别和维修人员档案。', path: '/admin/system/directory' }] : [])
])
</script>
<template>
  <section>
    <el-card shadow="never" class="welcome"><h2>基础服务</h2><p>欢迎，{{ auth.currentUser?.displayName }}。请选择需要使用的功能。</p></el-card>
    <div class="entry-grid"><el-card v-for="entry in entries" :key="entry.path" shadow="never">
      <h3>{{ entry.title }}</h3><p>{{ entry.detail }}</p>
      <el-button type="primary" plain @click="$router.push(entry.path)">进入{{ entry.title }}</el-button>
    </el-card></div>
  </section>
</template>
<style scoped>
.welcome { margin-bottom: 16px; }.entry-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); gap: 16px; }
h2 { margin: 0 0 8px; font-size: 20px; } h3 { margin: 0 0 12px; font-size: 16px; }
p { color: var(--el-text-color-regular); line-height: 1.6; overflow-wrap: anywhere; }
</style>
