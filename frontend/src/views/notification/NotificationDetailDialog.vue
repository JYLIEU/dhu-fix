<script setup lang="ts">
import { computed } from 'vue'
import type { NotificationItem } from '@/api/notification'
import {
  formatNotificationContent,
  formatNotificationType,
  formatShanghaiTime
} from '@/utils/m4Formatters'
import type { NotificationBusinessAction } from '@/utils/m4Navigation'

const props = withDefaults(
  defineProps<{
    notification: NotificationItem | null
    canAccessOrder: boolean
    checkingAccess: boolean
    historicalRelease: boolean
    businessAction: NotificationBusinessAction | null
    showReturnToCenter?: boolean
  }>(),
  { showReturnToCenter: false }
)

const emit = defineEmits<{
  close: []
  viewOrder: []
  openBusinessAction: []
  returnToNotifications: []
}>()

const typeMeta = computed(() =>
  props.notification ? formatNotificationType(props.notification.type) : { label: '系统消息', tagType: 'info' as const }
)

const displayContent = computed(() =>
  props.notification
    ? formatNotificationContent(props.notification.type, props.notification.content, props.notification.eventKey)
    : ''
)
</script>

<template>
  <el-dialog
    :model-value="notification !== null"
    title="通知详情"
    width="min(560px, 92vw)"
    append-to-body
    destroy-on-close
    @update:model-value="(open: boolean) => { if (!open) emit('close') }"
  >
    <div v-if="notification" class="notice-detail">
      <el-alert
        v-if="historicalRelease"
        type="info"
        show-icon
        :closable="false"
        title="该通知属于历史任务解除事件，不代表当前维修任务归属，请以当前维修任务为准。"
      />
      <el-alert
        v-else-if="notification.orderId && !checkingAccess && !canAccessOrder"
        type="warning"
        show-icon
        :closable="false"
        title="当前工单已无法访问，以下仅展示您本人有权查看的历史通知内容。"
      />

      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="消息类型">
          <el-tag :type="typeMeta.tagType" size="small" effect="plain">{{ typeMeta.label }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="关联工单">
          {{ notification.orderId ? `#${notification.orderId}` : '--' }}
        </el-descriptions-item>
        <el-descriptions-item label="阅读状态">
          <el-tag :type="notification.read ? 'info' : 'warning'" size="small">
            {{ notification.read ? '已读' : '未读' }}
          </el-tag>
          <span v-if="notification.readAt" class="read-at">
            （已读于 {{ formatShanghaiTime(notification.readAt) }}）
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="接收时间">
          {{ formatShanghaiTime(notification.createdAt) }}
        </el-descriptions-item>
        <el-descriptions-item label="消息正文">
          <div class="notice-content">{{ displayContent }}</div>
        </el-descriptions-item>
      </el-descriptions>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="emit('close')">关闭</el-button>
        <el-button v-if="showReturnToCenter" @click="emit('returnToNotifications')">返回消息中心</el-button>
        <el-button
          v-if="notification?.orderId && canAccessOrder && !checkingAccess"
          type="primary"
          plain
          @click="emit('viewOrder')"
        >
          查看相关工单
        </el-button>
        <el-button
          v-if="businessAction && canAccessOrder && !checkingAccess"
          type="primary"
          @click="emit('openBusinessAction')"
        >
          {{ businessAction.label }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.notice-detail {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.notice-content {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.5;
}
.read-at {
  margin-left: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.dialog-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}
</style>
