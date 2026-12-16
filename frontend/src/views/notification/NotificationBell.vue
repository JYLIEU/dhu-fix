<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getUnreadCount, listNotifications, markNotificationRead, type NotificationItem } from '@/api/notification'
import { useAuthStore } from '@/stores/auth'
import { emitNotificationSync, onNotificationSync } from '@/utils/m4NotificationSync'
import NotificationDetailDialog from './NotificationDetailDialog.vue'
import { useNotificationOrder } from './useNotificationOrder'
import { formatNotificationContent, formatNotificationType, formatShanghaiTime } from '@/utils/m4Formatters'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const {
  activeNotification,
  canAccessOrder,
  checkingAccess,
  historicalRelease,
  businessAction,
  openNotificationDetail,
  navigateToRelatedOrder,
  navigateToBusinessAction,
  clearNotificationDetail,
  returnToNotifications
} = useNotificationOrder()

const unreadCount = ref(0)
const recentItems = ref<NotificationItem[]>([])
const loadError = ref<string | null>(null)
let pollTimer: ReturnType<typeof setInterval> | null = null
let removeSyncListener: (() => void) | null = null
let requestSeq = 0

async function fetchUnreadCount() {
  if (!authStore.isAuthenticated) {
    unreadCount.value = 0
    return
  }
  const seq = ++requestSeq
  try {
    const res = await getUnreadCount()
    if (seq !== requestSeq) return
    unreadCount.value = res.unreadCount
  } catch {
    // 轮询静默容错，不打断用户当前主页面
  }
}

async function loadRecent() {
  if (!authStore.isAuthenticated) {
    recentItems.value = []
    return
  }
  const session = authStore.sessionVersion
  loadError.value = null
  try {
    const page = await listNotifications({ page: 1, size: 5 })
    if (session !== authStore.sessionVersion) return
    recentItems.value = page.records
  } catch {
    if (session !== authStore.sessionVersion) return
    recentItems.value = []
    loadError.value = '消息列表加载失败，请重试'
  }
}

async function handleItemClick(item: NotificationItem) {
  const returnTo = router.resolve({ name: 'notification-center', query: { selectedId: item.id } }).fullPath
  await openNotificationDetail(item, returnTo, async () => {
    if (!item.read) {
      const session = authStore.sessionVersion
      try {
        const updated = await markNotificationRead(item.id)
        if (session !== authStore.sessionVersion) return
        item.read = updated.read
        item.readAt = updated.readAt
        if (unreadCount.value > 0) unreadCount.value -= 1
        emitNotificationSync()
      } catch (error) {
        if (session === authStore.sessionVersion) ElMessage.error('标记已读失败，请稍后重试')
        throw error
      }
    }
  })
}

function startPolling() {
  stopPolling()
  if (!authStore.isAuthenticated) return
  pollTimer = setInterval(() => {
    if (typeof document === 'undefined' || document.visibilityState === 'visible') {
      fetchUnreadCount()
    }
  }, 30_000)
}

function stopPolling() {
  if (pollTimer !== null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function onVisibilityChange() {
  if (document.visibilityState === 'visible' && authStore.isAuthenticated) {
    fetchUnreadCount()
  }
}

watch(
  () => [authStore.isAuthenticated, authStore.sessionVersion],
  ([authed]) => {
    requestSeq++
    recentItems.value = []
    if (authed) {
      fetchUnreadCount()
      startPolling()
    } else {
      stopPolling()
      unreadCount.value = 0
      loadError.value = null
    }
  }
)

onMounted(() => {
  if (authStore.isAuthenticated) {
    fetchUnreadCount()
    startPolling()
  }
  removeSyncListener = onNotificationSync(() => {
    fetchUnreadCount()
  })
  if (typeof document !== 'undefined') {
    document.addEventListener('visibilitychange', onVisibilityChange)
  }
})

onBeforeUnmount(() => {
  stopPolling()
  removeSyncListener?.()
  if (typeof document !== 'undefined') {
    document.removeEventListener('visibilitychange', onVisibilityChange)
  }
})
</script>

<template>
  <el-popover placement="bottom-end" :width="340" trigger="click" @show="loadRecent">
    <template #reference>
      <el-badge :value="unreadCount" :hidden="unreadCount <= 0" :max="99" class="bell-badge">
        <el-button size="small" plain>消息提醒</el-button>
      </el-badge>
    </template>

    <div class="bell-popover">
      <div class="popover-header">
        <strong>最近消息</strong>
        <el-button type="primary" link size="small" @click="router.push('/notifications')">
          查看全部
        </el-button>
      </div>
      <el-alert v-if="loadError" type="error" :title="loadError" show-icon :closable="false">
        <template #default>
          <el-button type="primary" link size="small" @click="loadRecent">重试</el-button>
        </template>
      </el-alert>
      <el-empty v-else-if="recentItems.length === 0" description="暂无最新消息" :image-size="48" />
      <div v-else class="popover-list">
        <div
          v-for="item in recentItems"
          :key="item.id"
          class="popover-item"
          :class="{ unread: !item.read }"
          @click="handleItemClick(item)"
        >
          <div class="item-top">
            <el-tag size="small" :type="formatNotificationType(item.type).tagType">
              {{ formatNotificationType(item.type).label }}
            </el-tag>
            <span class="time">{{ formatShanghaiTime(item.createdAt) }}</span>
          </div>
          <div class="content">{{ formatNotificationContent(item.type, item.content, item.eventKey) }}</div>
        </div>
      </div>
    </div>
  </el-popover>
  <NotificationDetailDialog
    :notification="activeNotification"
    :can-access-order="canAccessOrder"
    :checking-access="checkingAccess"
    :historical-release="historicalRelease"
    :business-action="businessAction"
    :show-return-to-center="route.name !== 'notification-center'"
    @close="clearNotificationDetail"
    @view-order="() => navigateToRelatedOrder()"
    @open-business-action="() => navigateToBusinessAction()"
    @return-to-notifications="returnToNotifications"
  />
</template>

<style scoped>
.bell-badge {
  cursor: pointer;
}
.popover-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}
.popover-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.popover-item {
  padding: 8px;
  border-radius: 6px;
  cursor: pointer;
  border: 1px solid #ebeef5;
}
.popover-item.unread {
  background: #f0f9ff;
  border-color: #b3e19d;
}
.item-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}
.time {
  font-size: 12px;
  color: #909399;
}
.content {
  font-size: 13px;
  color: #303133;
  line-height: 1.4;
}
</style>
