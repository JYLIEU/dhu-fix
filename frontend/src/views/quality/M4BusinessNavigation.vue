<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { safeRedirect } from '@/router/authGuard'
import { useAuthStore } from '@/stores/auth'
import { businessReturnPath, m2DetailReturnPath, m2QualitySource, positiveQueryInteger, qualityReturnPath } from '@/utils/m4Navigation'
import NotificationBell from '@/views/notification/NotificationBell.vue'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const roles = computed(() => auth.currentUser?.roles ?? [])
const isInM4 = computed(() => route.matched.some((record) => record.path === '/m4'))

const qualityPath = computed(() => {
  if (!router.hasRoute('quality-workbench') || !safeRedirect(router, '/quality/workbench', roles.value)) return undefined
  if (route.name === 'quality-workbench') return route.fullPath
  const linkedOrderId = positiveQueryInteger(route.params.orderId)
  const from = typeof route.name === 'string' ? route.name : undefined
  const previousQuality = route.name === 'm2-order-detail'
    ? m2DetailReturnPath(router, route.query, roles.value, linkedOrderId)
    : businessReturnPath(router, route.query.returnTo, roles.value, ['quality-workbench'], from)
  if (previousQuality && (!linkedOrderId || positiveQueryInteger(router.resolve(previousQuality).query.orderId) === linkedOrderId)) {
    return previousQuality
  }
  const source = m2QualitySource(route.name)
  const returnTo = qualityReturnPath(router, { orderId: route.params.orderId, source, returnTo: route.fullPath }, roles.value)
  return {
    name: 'quality-workbench',
    query: {
      orderId: linkedOrderId,
      repairRound: linkedOrderId ? positiveQueryInteger(route.query.repairRound) : undefined,
      source: returnTo ? source : undefined,
      returnTo
    }
  }
})
const notificationPath = computed(() => router.hasRoute('notification-center') && safeRedirect(router, '/notifications', roles.value))
</script>

<template>
  <div class="service-navigation">
    <router-link v-if="!isInM4 && qualityPath" :to="qualityPath">验收与评价</router-link>
    <NotificationBell v-if="notificationPath" />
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
