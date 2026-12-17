<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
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
const canCancel = computed(() => auth.currentUser?.roles.length === 1 && auth.currentUser.roles[0] === 'REPORTER')
const dialogOpen = ref(false)
const currentPassword = ref('')
let dialogVersion = -1

function openCancellation() {
  if (busy.value || !canCancel.value) return
  dialogVersion = auth.sessionVersion
  currentPassword.value = ''
  dialogOpen.value = true
}

function closeCancellation() {
  dialogOpen.value = false
  currentPassword.value = ''
  dialogVersion = -1
}

async function confirmCancellation() {
  if (!dialogOpen.value || busy.value || !currentPassword.value.trim()) return
  if (!canCancel.value || dialogVersion !== auth.sessionVersion) {
    closeCancellation()
    return
  }
  busy.value = true
  try {
    await auth.cancelAccount(currentPassword.value)
    closeCancellation()
    ElMessage.success('账号已注销')
  } catch {
    // 公共提示展示密码错误、未完成报修等具体原因。
    currentPassword.value = ''
  } finally { busy.value = false }
}
</script>
<template>
  <el-card shadow="never">
    <template #header><div class="account-card-header">账号安全</div></template>
    <p class="page-helper-text">修改密码后需重新登录；暂时离开可直接退出登录。</p>
    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="password-form" @submit.prevent="save">
      <el-form-item label="原密码" prop="oldPassword"><el-input v-model="form.oldPassword" type="password" autocomplete="current-password" :disabled="busy" /></el-form-item>
      <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
      <el-form-item label="确认新密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" autocomplete="new-password" :disabled="busy" /></el-form-item>
      <div class="security-actions">
        <el-button type="primary" native-type="submit" :disabled="busy">修改密码并重新登录</el-button>
        <el-button native-type="button" :disabled="busy" @click="logout">退出登录</el-button>
      </div>
    </el-form>
    <template v-if="canCancel">
      <el-button link type="danger" class="cancel-entry" :disabled="busy" @click="openCancellation">注销账号</el-button>
      <el-dialog v-model="dialogOpen" title="确认注销账号" width="min(420px, 92vw)" append-to-body destroy-on-close
        :show-close="!busy" :close-on-press-escape="!busy" :close-on-click-modal="false" @close="closeCancellation">
        <p class="cancel-warning">请先处理完所有未结束的报修！注销后将无法登录，历史报修记录和评价仍会保留。</p>
        <el-input v-model="currentPassword" type="password" autocomplete="current-password" aria-label="当前密码"
          placeholder="请输入当前密码确认注销" :disabled="busy" />
        <template #footer>
          <el-button :disabled="busy" @click="closeCancellation">暂不注销</el-button>
          <el-button type="danger" :loading="busy" :disabled="busy || !currentPassword.trim()" @click="confirmCancellation">确认注销</el-button>
        </template>
      </el-dialog>
    </template>
  </el-card>
</template>
<style scoped>
.password-form { max-width: 600px; }
.security-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.security-actions :deep(.el-button + .el-button) { margin-left: 0; }
.cancel-entry { margin-top: 18px; }
.cancel-warning { margin: 0 0 14px; line-height: 1.6; }
</style>
