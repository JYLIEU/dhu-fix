<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { authenticatedDestination, safeRedirect } from '../router/authGuard'
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const returnPath = computed(() => {
  const roles = auth.currentUser?.roles ?? []
  const requestedReturn = safeRedirect(router, route.query.returnTo, roles)
  return requestedReturn && /^\/(m2|maintenance|inventory|quality|statistics|notifications|admin\/(sla-rules|sla-events|operation-logs))(\/|\?|#|$)/.test(requestedReturn) ? requestedReturn : authenticatedDestination(router, undefined, roles)
})
</script>

<template>
  <div class="m1-content">
    <router-link class="home-link" :to="returnPath">返回业务工作台</router-link>
    <router-view />
  </div>
</template>

<style scoped>
.home-link { display: inline-block; margin-bottom: 16px; color: var(--el-color-primary); }
</style>
