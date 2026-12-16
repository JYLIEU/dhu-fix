<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { safeRedirect } from '@/router/authGuard'
import { useAuthStore } from '@/stores/auth'
import NotificationBell from '@/views/notification/NotificationBell.vue'

const router = useRouter()
const auth = useAuthStore()
const roles = computed(() => auth.currentUser?.roles ?? [])
const notificationPath = computed(() => router.hasRoute('notification-center') && safeRedirect(router, '/notifications', roles.value))
</script>

<template>
  <div class="service-navigation">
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
</style>
