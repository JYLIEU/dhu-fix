<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
const auth = useAuthStore()
const formRef = ref<FormInstance>()
const busy = ref(false)
const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [{ validator: (_r, value, done) => {
    done(typeof value !== 'string' || !value.trim() || value.length < 8 || new TextEncoder().encode(value).length > 72
      ? new Error('新密码至少8位且UTF-8长度不超过72字节') : undefined)
  }, trigger: 'blur' }],
  confirmPassword: [{ validator: (_r, value, done) => done(value !== form.newPassword ? new Error('两次新密码不一致') : undefined), trigger: 'blur' }]
}
async function save() {
  if (busy.value || !await formRef.value?.validate().catch(() => false)) return
  if (busy.value) return
  busy.value = true
  try {
    await auth.changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    ElMessage.success('密码已修改，请重新登录')
  } catch { /* 公共HTTP层统一提示。 */ }
  finally { busy.value = false }
}
async function logout() {
  if (busy.value) return
  busy.value = true
  try { await auth.logout() }
  catch { /* 公共HTTP已经提示失败；Store仍清理本地会话，不重复弹窗。 */ }
  finally { busy.value = false }
}
</script>
<template>
  <main class="security-page">
    <el-card shadow="never">
      <template #header>修改密码与退出</template>
      <p>{{ auth.currentUser?.displayName }}</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="save">
        <el-form-item label="原密码" prop="oldPassword"><el-input v-model="form.oldPassword" type="password" autocomplete="current-password" :disabled="busy" /></el-form-item>
        <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy">修改密码并重新登录</el-button>
      </el-form>
      <p>修改密码或退出登录会使本账号此前签发的所有Access Token失效。</p>
      <el-button :disabled="busy" @click="logout">退出登录</el-button>
      <router-link to="/account/profile">查看个人信息</router-link>
    </el-card>
  </main>
</template>
<style scoped>
.security-page { max-width: 640px; }
p { color: var(--el-text-color-regular); overflow-wrap: anywhere; } a { margin-left: 16px; color: var(--el-color-primary); }
</style>
