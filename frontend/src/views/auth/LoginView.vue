<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import { authenticatedDestination } from '../../router/authGuard'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const formRef = ref<FormInstance>()
const form = reactive({ username: '', password: '' })
const rules: FormRules = {
  username: [{ required: true, message: '请输入登录账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function submit() {
  if (auth.isLoading || !await formRef.value?.validate().catch(() => false)) return
  try {
    if (await auth.login({ ...form })) {
      await router.replace(authenticatedDestination(router, route.query.redirect, auth.currentUser?.roles ?? []))
    }
  } catch {
    // 认证请求错误由唯一 Axios 拦截器显示，避免重复提示。
  } finally {
    form.password = ''
  }
}
</script>

<template>
  <main class="login-page">
    <el-card shadow="never" class="login-card">
      <h1>DHU Fix</h1>
      <p>校园报修与工单协同管理系统</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="form.username" autocomplete="username" placeholder="请输入登录账号" :disabled="auth.isLoading" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" autocomplete="current-password" show-password :disabled="auth.isLoading" />
        </el-form-item>
        <el-button class="login-button" type="primary" native-type="submit" :loading="auth.isLoading">登录</el-button>
      </el-form>
      <p class="session-hint">刷新或关闭页面后需要重新登录。使用公共电脑时，请在离开前退出登录。</p>
      <router-link to="/register">没有账号，注册报修账号</router-link>
    </el-card>
  </main>
</template>

<style scoped>
.login-page { min-height: calc(100vh - 16px); display: grid; place-items: center; background: #f5f7fa; padding: 24px; box-sizing: border-box; }
.login-card { width: 100%; max-width: 400px; }
h1 { color: #1f2d3d; font-size: 22px; margin: 0 0 8px; }
p { color: #606266; margin: 0 0 24px; }
.login-button { width: 100%; }
.session-hint { margin: 20px 0 16px; color: #909399; font-size: 13px; }
a { color: var(--el-color-primary); display: block; text-align: center; font-size: 14px; text-decoration: none; line-height: 24px; }
a:hover { text-decoration: underline; }
</style>
