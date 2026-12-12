<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getUnreadCount, listNotifications, markNotificationRead, type NotificationItem } from '@/api/notification'
import { formatNotificationType, formatShanghaiTime } from '@/utils/m4Formatters'

const router = useRouter()
const unreadCount = ref(0)
const recentItems = ref<NotificationItem[]>([])
let pollTimer: ReturnType<typeof setInterval> | null = null

async function fetchUnreadCount() {
  try {
    const res = await getUnreadCount()
    unreadCount.value = res.unreadCount
  } catch {
    // 静默容错：认证未接入或网络瞬时波动时不打断用户当前页面
  }
}

async function loadRecent() {
  try {
    const page = await listNotifications({ page: 1, size: 5 })
    recentItems.value = page.records
  } catch {
    recentItems.value = []
  }
}

async function handleItemClick(item: NotificationItem) {
  if (!item.read) {
    await markNotificationRead(item.id).catch(() => undefined)
    item.read = true
    if (unreadCount.value > 0) unreadCount.value -= 1
  }
  if (item.orderId) {
    // M2 工单详情页接入后可切换为工单详情路由
    router.push({ path: '/quality/workbench', query: { orderId: String(item.orderId) } })
  } else {
    router.push('/notifications')
  }
}

function startPolling() {
  stopPolling()
  pollTimer = setInterval(() => {
    if (document.visibilityState === 'visible') {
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
  if (document.visibilityState === 'visible') {
    fetchUnreadCount()
  }
}

onMounted(() => {
  fetchUnreadCount()
  startPolling()
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeUnmount(() => {
  stopPolling()
  document.removeEventListener('visibilitychange', onVisibilityChange)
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
      <el-empty v-if="recentItems.length === 0" description="暂无最新消息" :image-size="48" />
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
          <div class="content">{{ item.content }}</div>
        </div>
      </div>
    </div>
  </el-popover>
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
