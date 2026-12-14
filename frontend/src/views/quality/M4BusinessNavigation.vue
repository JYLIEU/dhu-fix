<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { safeRedirect } from '@/router/authGuard'
import { useAuthStore } from '@/stores/auth'
import { businessReturnPath, positiveQueryInteger } from '@/utils/m4Navigation'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const roles = computed(() => auth.currentUser?.roles ?? [])
const isInM4 = computed(() => route.matched.some((record) => record.path === '/m4'))

const qualityPath = computed(() => {
  if (!router.hasRoute('quality-workbench') || !safeRedirect(router, '/quality/workbench', roles.value)) return undefined
  if (route.name === 'quality-workbench') return route.fullPath
  const linkedOrderId = positiveQueryInteger(route.params.orderId)
  const canReturnTo = ['m2-order-detail', 'm2-orders', 'repair-workspace', 'maintenance-tasks'].some((name) => name === route.name)
  const returnTo = canReturnTo ? route.fullPath : undefined
  return businessReturnPath(router, route.query.returnTo, roles.value, ['quality-workbench']) ?? {
    name: 'quality-workbench',
    query: { orderId: linkedOrderId, returnTo }
  }
})
const notificationPath = computed(() => router.hasRoute('notification-center') && safeRedirect(router, '/notifications', roles.value))
</script>

<template>
  <div v-if="!isInM4" class="service-navigation">
    <router-link v-if="qualityPath" :to="qualityPath">验收与评价</router-link>
    <router-link v-if="notificationPath" :to="notificationPath">我的消息中心</router-link>
  </div>
</template>

<style scoped>
.service-navigation {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-right: auto;
  flex-wrap: wrap;
}
a {
  color: var(--el-text-color-regular);
  font-size: 13px;
  text-decoration: none;
}
a:hover,
.router-link-exact-active {
  color: var(--el-color-primary);
}
</style>
