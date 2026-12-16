<script setup lang="ts">
import { ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { compensateLocalNotifications, executeLocalSla, previewLocalSla, type SlaLocalPreview } from '@/api/sla'
import { formatOrderStatus, formatShanghaiTime, formatSlaEventStatus } from '@/utils/m4Formatters'

const emit = defineEmits<{ processed: [] }>()
const fixtures = [
  { id: 34, orderNo: 'M4-TEST-TIMEOUT' },
  { id: 35, orderNo: 'M4-TEST-REPAIR-TIMEOUT' }
]
const selectedId = ref(34)
const current = ref<SlaLocalPreview>()
const busy = ref(false)
const feedback = ref('')
const failed = ref(false)

function clear() {
  current.value = undefined
  feedback.value = ''
  failed.value = false
}

async function preview() {
  const order = fixtures.find((fixture) => fixture.id === selectedId.value)
  if (!order) return
  clear()
  busy.value = true
  try {
    current.value = await previewLocalSla(order.id, order.orderNo)
  } catch {
    failed.value = true
    feedback.value = '预览失败，请核对验收工单和系统管理员权限'
  } finally {
    busy.value = false
  }
}

async function apply(compensate: boolean) {
  const order = current.value
  if (!order || busy.value) return
  busy.value = true
  feedback.value = ''
  failed.value = false
  try {
    await ElMessageBox.confirm(
      `确认${compensate ? '补偿通知' : '执行超时处置'}？操作范围为工单 ${order.orderNo}（ID ${order.orderId}）。`,
      '单工单验收确认', { type: 'warning' }
    )
    if (compensate) {
      const result = await compensateLocalNotifications(order.orderId, order.orderNo)
      failed.value = result.failedFlowIds.length > 0
      feedback.value = failed.value
        ? `已核对 ${result.checkedFlows} 条流转。以下流转投递失败或没有有效接收人：${result.failedFlowIds.join('、')}`
        : `已核对 ${result.checkedFlows} 条流转，所需通知已存在或已补齐。`
    } else {
      const event = await executeLocalSla(order)
      feedback.value = `事件 ${event.eventKey}，${formatSlaEventStatus(event.status).label}`
      if (event.lastError) feedback.value += `。 ${event.lastError}`
      failed.value = Boolean(event.lastError) || ['FAILED', 'SKIPPED_CONFLICT'].includes(event.status)
      current.value = undefined
      emit('processed')
    }
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    failed.value = true
    feedback.value = '操作未取得结果，请重新预览并查看处置记录'
    current.value = undefined
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-card shadow="never" class="local-acceptance">
    <template #header>本地单工单验收</template>
    <el-select v-model="selectedId" :disabled="busy" aria-label="验收工单" style="width: 280px" @change="clear">
      <el-option v-for="fixture in fixtures" :key="fixture.id" :value="fixture.id" :label="fixture.orderNo" />
    </el-select>
    <el-button :loading="busy" @click="preview">预览</el-button>
    <el-descriptions v-if="current" :column="2" border>
      <el-descriptions-item label="工单">{{ current.orderNo }}（ID {{ current.orderId }}）</el-descriptions-item>
      <el-descriptions-item label="状态">{{ formatOrderStatus(current.status).label }}</el-descriptions-item>
      <el-descriptions-item label="维修人员 ID">{{ current.workerId ?? '未分派' }}</el-descriptions-item>
      <el-descriptions-item label="维修轮次 / 版本">{{ current.repairRound }} / {{ current.version }}</el-descriptions-item>
      <el-descriptions-item label="截止时间">{{ formatShanghaiTime(current.deadline) }}</el-descriptions-item>
      <el-descriptions-item label="超时资格">{{ current.eligible ? '符合' : '不符合' }}</el-descriptions-item>
      <el-descriptions-item label="预计处置">{{ current.action }}</el-descriptions-item>
      <el-descriptions-item v-if="current.event" label="已有事件">
        {{ formatSlaEventStatus(current.event.status).label }} {{ current.event.lastError }}
      </el-descriptions-item>
    </el-descriptions>
    <div v-if="current" class="actions">
      <el-button type="primary" :disabled="!current.eligible || busy" @click="apply(false)">仅处理此单</el-button>
      <el-button :disabled="busy" @click="apply(true)">补偿此单通知</el-button>
    </div>
    <el-alert v-if="feedback" :title="feedback" :type="failed ? 'warning' : 'info'" :closable="false" show-icon />
  </el-card>
</template>

<style scoped>
.local-acceptance,
.el-descriptions,
.actions,
.el-alert {
  margin-block: 12px;
}
</style>
