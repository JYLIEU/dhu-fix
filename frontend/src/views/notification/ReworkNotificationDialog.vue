<script setup lang="ts">
import { formatShanghaiTime } from '@/utils/m4Formatters'
import type { ReworkNotificationHistory } from '@/utils/m4Navigation'

defineProps<{ history: ReworkNotificationHistory | null }>()
const emit = defineEmits<{ close: []; returnToNotifications: [] }>()
</script>

<template>
  <el-dialog
    :model-value="history !== null"
    title="历史返修通知"
    width="min(480px, 92vw)"
    append-to-body
    destroy-on-close
    @update:model-value="(open: boolean) => { if (!open) emit('close') }"
  >
    <div v-if="history">
      <el-alert type="info" show-icon :closable="false" title="当前工单已无法访问。以下是您收到的原返修通知。" />
      <p>工单 #{{ history.orderId }} · 第 {{ history.repairRound }} 轮</p>
      <p class="notice-content">{{ history.content }}</p>
      <p>{{ formatShanghaiTime(history.createdAt) }}</p>
    </div>
    <template #footer>
      <el-button @click="emit('close')">关闭</el-button>
      <el-button type="primary" @click="emit('returnToNotifications')">返回消息中心</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.notice-content {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
