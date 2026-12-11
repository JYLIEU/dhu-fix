<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../../stores/auth'
import { authenticatedDestination, LOGIN_PATH } from '../../router/authGuard'

const router = useRouter()
const auth = useAuthStore()

const isAuthenticated = computed(() => auth.isAuthenticated)
const primaryActionLabel = computed(() => isAuthenticated.value ? '返回业务工作台' : '前往登录')

function goToSafeDestination() {
  const destination = auth.isAuthenticated
    ? authenticatedDestination(router, undefined, auth.currentUser?.roles ?? [])
    : LOGIN_PATH

  void router.replace(destination)
}

function goBack() {
  router.back()
}
</script>

<template>
  <main class="not-found-page">
    <section class="not-found-card" aria-labelledby="not-found-title">
      <div class="not-found-code" aria-hidden="true">404</div>
      <p class="not-found-eyebrow">PAGE NOT FOUND</p>
      <h1 id="not-found-title">这个页面暂时不存在</h1>
      <p class="not-found-description">
        你访问的地址可能有误、已被调整，或者页面暂时不可用。
      </p>

      <div class="not-found-actions">
        <el-button type="primary" size="large" @click="goToSafeDestination">
          {{ primaryActionLabel }}
        </el-button>
        <el-button size="large" @click="goBack">返回上一页</el-button>
      </div>

      <p class="not-found-footnote">DHU Fix · 校园报修服务平台</p>
    </section>
  </main>
</template>

<style scoped>
.not-found-page {
  box-sizing: border-box;
  display: flex;
  min-height: calc(100vh - 40px);
  align-items: center;
  justify-content: center;
  padding: 32px 20px;
  background: #f5f7fa;
}

.not-found-card {
  box-sizing: border-box;
  width: min(100%, 640px);
  padding: clamp(28px, 6vw, 56px);
  border: 1px solid var(--el-border-color-light);
  border-radius: 16px;
  background: #fff;
  box-shadow: 0 12px 36px rgb(31 45 61 / 7%);
  text-align: center;
}

.not-found-code {
  color: var(--el-color-primary);
  font-size: clamp(76px, 15vw, 116px);
  font-weight: 750;
  letter-spacing: -0.07em;
  line-height: 1;
}

.not-found-eyebrow {
  margin: 14px 0 10px;
  color: var(--el-text-color-secondary);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.2em;
}

h1 {
  margin: 0;
  color: var(--el-text-color-primary);
  font-size: clamp(20px, 3vw, 25px);
  font-weight: 650;
}

.not-found-description {
  margin: 14px auto 0;
  max-width: 420px;
  color: var(--el-text-color-secondary);
  font-size: 14px;
  line-height: 1.8;
}

.not-found-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 12px;
  margin-top: 28px;
}

.not-found-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.not-found-footnote {
  margin: 34px 0 0;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

@media (max-width: 480px) {
  .not-found-page {
    padding: 18px 12px;
  }

  .not-found-card {
    padding: 32px 20px;
  }

  .not-found-actions {
    flex-direction: column;
  }

  .not-found-actions .el-button {
    width: 100%;
    margin-left: 0;
  }
}
</style>
