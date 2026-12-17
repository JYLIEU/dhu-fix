<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { compensateLocalNotifications, executeLocalSla, previewLocalSla, type SlaEventItem, type SlaLocalPreview } from '@/api/sla'
import { listWorkers, type WorkerDirectoryItem } from '@/api/system'
import { formatOrderStatus, formatShanghaiTime, formatSlaEventStatus } from '@/utils/m4Formatters'

const emit = defineEmits<{ processed: [] }>()
const fixtures = [
  {
    id: 34, orderNo: 'M4-TEST-TIMEOUT', label: '接单超时自动改派测试',
    description: '验证超时改派、原任务解除和达到改派上限后的管理员升级通知。'
  },
  {
    id: 35, orderNo: 'M4-TEST-REPAIR-TIMEOUT', label: '维修超时提醒测试',
    description: '验证维修人员收到超时提醒，工单继续由当前维修人员处理。'
  }
]
const selectedId = ref(34)
const current = ref<SlaLocalPreview>()
const busy = ref(false)
const feedback = ref('')
const failed = ref(false)
const worker = ref<WorkerDirectoryItem>()
const selected = computed(() => fixtures.find((fixture) => fixture.id === selectedId.value))
const terminal = ['REASSIGNED', 'NOTIFIED', 'SKIPPED_CONFLICT', 'ESCALATED', 'FAILED']
const canExecute = computed(() => {
  const order = current.value
  return order?.eligible === true && (!order.event || !terminal.includes(order.event.status))
})

function eventResult(event: SlaEventItem) {
  if (event.eventType === 'ACCEPT_TIMEOUT' && event.status === 'NOTIFIED') return '候选维修人员不足，已转待派单并通知校区后勤管理员'
  if (event.status === 'ESCALATED') return '已升级，需校区后勤管理员介入'
  if (event.status === 'RETRY_WAIT' && event.nextRetryAt) return `等待重试，最早可重试时间为 ${formatShanghaiTime(event.nextRetryAt)}`
  return formatSlaEventStatus(event.status).label
}

async function loadWorker(workerId: number) {
  try {
    for (let page = 1; ; page++) {
      const data = await listWorkers({ page, size: 100 })
      const match = data.records.find((entry) => entry.workerId === workerId)
      if (match || page * data.size >= data.total || data.records.length === 0) return match
    }
  } catch {
    return undefined
  }
}

function clear() {
  current.value = undefined
  worker.value = undefined
  feedback.value = ''
  failed.value = false
}

async function preview() {
  const order = selected.value
  if (!order) return
  clear()
  busy.value = true
  try {
    current.value = await previewLocalSla(order.id, order.orderNo)
    if (current.value.workerId !== null) worker.value = await loadWorker(current.value.workerId)
  } catch {
    failed.value = true
    feedback.value = '预览失败，请核对验收工单和系统管理员权限'
  } finally {
    busy.value = false
  }
}

async function apply(compensate: boolean) {
  const order = current.value
  if (!order || busy.value || (!compensate && !canExecute.value)) return
  busy.value = true
  feedback.value = ''
  failed.value = false
  try {
    await ElMessageBox.confirm(
      `确认${compensate ? '补偿工单通知' : '执行超时处置'}？操作范围为工单 ${order.orderNo}（ID ${order.orderId}）。`,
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
      feedback.value = `${eventResult(event)}。事件键 ${event.eventKey}`
      if (event.lastError) feedback.value += `。 ${event.lastError}`
      failed.value = Boolean(event.lastError) || ['FAILED', 'SKIPPED_CONFLICT'].includes(event.status)
      current.value = undefined
      emit('processed')
    }
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    failed.value = true
    const status = (error as { response?: { status?: number } } | null)?.response?.status
    feedback.value = status === 409
      ? '工单版本、阶段或截止时间已变化，请重新预览后确认。'
      : compensate ? '通知补偿失败，请重新预览后重试，或查看操作审计。'
        : '未取得处置结果，请重新预览并查看处置记录。'
    current.value = undefined
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-card shadow="never" class="local-acceptance">
    <template #header>本地单工单验收</template>
    <p class="page-helper-text">仅在本地测试环境关闭自动超时处置后可用。每次只预览或处理所选测试工单。</p>
    <el-form-item label="选择测试工单" for="local-sla-fixture">
      <el-select id="local-sla-fixture" v-model="selectedId" :disabled="busy" style="width: 360px" @change="clear">
        <el-option v-for="fixture in fixtures" :key="fixture.id" :value="fixture.id"
          :label="`${fixture.label}（${fixture.orderNo}）`" />
      </el-select>
      <el-button :loading="busy" @click="preview">预览工单</el-button>
    </el-form-item>
    <p class="page-helper-text" v-if="selected">{{ selected.description }}</p>
    <el-descriptions v-if="current" :column="2" border>
      <el-descriptions-item label="工单">{{ current.orderNo }}（ID {{ current.orderId }}）</el-descriptions-item>
      <el-descriptions-item label="工单状态">{{ formatOrderStatus(current.status).label }}</el-descriptions-item>
      <el-descriptions-item label="维修人员">
        <template v-if="worker">{{ worker.displayName }}（{{ worker.username }}，ID {{ current.workerId }}）</template>
        <template v-else>{{ current.workerId === null ? '未分派' : `人员 ID ${current.workerId}` }}</template>
      </el-descriptions-item>
      <el-descriptions-item label="维修轮次">第 {{ current.repairRound }} 轮（版本 {{ current.version }}）</el-descriptions-item>
      <el-descriptions-item label="连续改派次数">{{ current.consecutiveTimeoutReassigns ?? '暂无数据' }}</el-descriptions-item>
      <el-descriptions-item label="当前阶段截止时间">{{ formatShanghaiTime(current.deadline) }}</el-descriptions-item>
      <el-descriptions-item label="超时资格">{{ current.eligible ? '已超时' : '当前不可处置' }}</el-descriptions-item>
      <el-descriptions-item label="预计处置">{{ current.action }}</el-descriptions-item>
      <el-descriptions-item v-if="current.event" label="已有处置记录">
        {{ terminal.includes(current.event.status) ? '本阶段已处置。' : '' }}
        {{ eventResult(current.event) }} {{ current.event.lastError }}（{{ current.event.eventKey }}）
      </el-descriptions-item>
    </el-descriptions>
    <div v-if="current" class="actions">
      <el-button type="primary" :disabled="!canExecute || busy" @click="apply(false)">执行超时处置</el-button>
      <el-button :disabled="busy" @click="apply(true)">补偿工单通知</el-button>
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
