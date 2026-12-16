<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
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
      ? new Error('新密码至少 8 个字符，最多 72 字节，中文通常占 3 字节') : undefined)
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
async function cancelAccount() {
  if (busy.value) return
  const version = auth.sessionVersion
  busy.value = true
  try {
    const result = await ElMessageBox.prompt('注销后无法登录，管理员也无法恢复账号。请输入当前密码确认。', '确认注销账号', {
      type: 'warning', inputType: 'password', confirmButtonText: '确认注销', cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger', inputValidator: value => !!value?.trim() || '请输入当前密码'
    })
    if (auth.sessionVersion !== version) return
    await auth.cancelAccount(result.value)
    ElMessage.success('账号已注销')
  } catch { /* 用户取消或由 HTTP 层提示失败 */ }
  finally { busy.value = false }
}
</script>
<template>
  <main class="security-page">
    <el-card shadow="never">
      <template #header>修改密码与退出</template>
      <p>{{ auth.currentUser?.displayName }}，修改密码后请用新密码重新登录。只想结束本次使用，请直接点击「退出登录」。</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="save">
        <el-form-item label="原密码" prop="oldPassword"><el-input v-model="form.oldPassword" type="password" autocomplete="current-password" :disabled="busy" /></el-form-item>
        <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy">修改密码并重新登录</el-button>
      </el-form>
      <div class="security-actions">
        <el-button type="primary" plain :disabled="busy" @click="logout">退出登录</el-button>
      </div>
    </el-card>
    <el-card v-if="auth.currentUser?.roles.length === 1 && auth.currentUser.roles[0] === 'REPORTER'"
      shadow="never" class="danger-zone">
      <template #header>注销账号</template>
      <p>请先处理完所有未结束的报修。注销后将无法登录，历史报修记录和评价仍会保留。</p>
      <el-button type="danger" :disabled="busy" @click="cancelAccount">注销账号</el-button>
    </el-card>
  </main>
</template>
<style scoped>
.security-actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 10px; }
.security-actions :deep(.el-button + .el-button) { margin-left: 0; }
.danger-zone :deep(.el-card__body) { padding-top: 12px; }
.danger-zone p { margin: 0 0 14px; }
.danger-zone { margin-top: 20px; border-color: var(--el-color-danger-light-5); }
.security-page { max-width: 640px; }
p { color: var(--el-text-color-regular); overflow-wrap: anywhere; }
</style>
