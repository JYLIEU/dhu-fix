
<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useRouter } from 'vue-router'
import { register } from '../../api/auth'

const router = useRouter()
const formRef = ref<FormInstance>()
const busy = ref(false)
const form = reactive({
  username: '',
  displayName: '',
  password: '',
  confirmation: ''
})

const rules: FormRules = {
  username: [
    { required: true, whitespace: true, message: '请输入登录账号', trigger: 'blur' },
    { max: 64, message: '登录账号不能超过64个字符', trigger: 'blur' }
  ],
  displayName: [
    { required: true, whitespace: true, message: '请输入显示名称', trigger: 'blur' },
    { max: 100, message: '显示名称不能超过100字', trigger: 'blur' }
  ],
  password: [{
    validator: (_r, value, done) => done(
        typeof value !== 'string' ||
        !value.trim() ||
        value.length < 8 ||
        new TextEncoder().encode(value).length > 72
            ? new Error('密码至少8位且UTF-8长度不超过72字节')
            : undefined
    ),
    trigger: 'blur'
  }],
  confirmation: [{
    validator: (_r, value, done) => done(
        !value || value !== form.password
            ? new Error('两次密码不一致')
            : undefined
    ),
    trigger: 'blur'
  }]
}

async function submit() {
  if (busy.value || !await formRef.value?.validate().catch(() => false) || busy.value) return

  busy.value = true
  try {
    await register({
      username: form.username.trim(),
      displayName: form.displayName.trim(),
      password: form.password
    })
    form.password = ''
    form.confirmation = ''
    ElMessage.success('注册成功，请使用新账号登录')
    await router.replace('/login')
  } catch {
    // 公共HTTP统一提示；失败保留输入。
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="register-page">
    <el-card shadow="never" class="register-card">
      <h1>创建报修账号</h1>
      <p>DHU Fix · 校园报修与工单协同管理系统</p>

      <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          @submit.prevent="submit"
      >
        <el-form-item label="登录账号" prop="username">
          <el-input
              v-model="form.username"
              autocomplete="username" placeholder="请输入登录账号"
              :maxlength="64"
              :disabled="busy"
          />
          <div class="username-counter">
            <span
                :class="{ 'at-limit': form.username.length >= 64 }"
                class="username-hint"
            >
              {{
                form.username.length >= 64
                    ? '已达到64字符上限，无法继续输入'
                    : '登录账号最多64个字符'
              }}
            </span>
            <span
                :class="{ 'at-limit': form.username.length >= 64 }"
                class="username-count"
            >
              {{ form.username.length }} / 64
            </span>
          </div>
        </el-form-item>

        <el-form-item label="显示名称" prop="displayName">
          <el-input
              v-model="form.displayName"
              :maxlength="100"
              :disabled="busy"
          />
        </el-form-item>

        <el-form-item label="密码" prop="password">
          <el-input
              v-model="form.password"
              type="password"
              show-password
              autocomplete="new-password"
              :disabled="busy"
          />
        </el-form-item>

        <el-form-item label="确认密码" prop="confirmation">
          <el-input
              v-model="form.confirmation"
              type="password"
              autocomplete="new-password"
              :disabled="busy"
          />
        </el-form-item>

        <el-button
            type="primary"
            native-type="submit"
            :loading="busy"
            class="submit"
        >
          注册
        </el-button>
      </el-form>

      <p class="hint">普通注册仅授予报修用户（REPORTER）角色。</p>
      <router-link to="/login">已有账号，返回登录</router-link>
    </el-card>
  </main>
</template>

<style scoped>
.register-page {
  min-height: calc(100vh - 16px);
  display: grid;
  place-items: center;
  padding: 24px;
  box-sizing: border-box;
  background: #f5f7fa;
}

.register-card {
  width: 100%;
  max-width: 400px;
}

h1 {
  font-size: 22px;
  color: #1f2d3d;
  margin: 0 0 8px;
}

p {
  color: var(--el-text-color-regular);
  margin: 0 0 24px;
}

.username-counter {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin-top: 6px;
  line-height: 18px;
  font-size: 12px;
}

.username-hint,
.username-count {
  color: var(--el-text-color-secondary);
}

.username-hint.at-limit,
.username-count.at-limit {
  color: var(--el-color-warning);
  font-weight: 600;
}

.submit {
  width: 100%;
}

.hint {
  margin: 16px 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

a {
  color: var(--el-color-primary);
}
</style>
