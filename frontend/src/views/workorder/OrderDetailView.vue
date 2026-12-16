<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  cancelOrder,
  getOrder,
  listOrderAttachments,
  listOrderFlows,
  resubmitOrder,
  type OrderAttachmentView,
  type OrderFlowView,
  type OrderView
} from '@/api/orders'
import { downloadFileContent } from '@/api/files'
import { getEvaluation, listOrderRepairRecords } from '@/api/evaluation'
import { listDispatchRecords, listCandidates, redispatchAfterRework, transferOrder, type DispatchRecordView, type WorkerCandidate } from '@/api/dispatch'
import QualityActionPanel from '@/views/quality/QualityActionPanel.vue'
import { useOrderDirectoryLabels } from '@/composables/useOrderDirectoryLabels'
import { useAuthStore } from '@/stores/auth'
import { businessReturnPath, m2DetailReturnPath, positiveQueryInteger } from '@/utils/m4Navigation'
import {
  deadlineLabelForStatus,
  flowActionText,
  formatOrderDeadline,
  formatTime,
  priorityText,
  statusTag,
  statusText
} from '@/utils/m2Formatters'

const route = useRoute()
const router = useRouter()
const entryQuery = computed(() => ({ ...route.query }))
const authStore = useAuthStore()
const orderId = computed(() => positiveQueryInteger(route.params.orderId) ?? 0)
const detailError = ref('')
let detailSequence = 0
const order = ref<OrderView>()
const flows = ref<OrderFlowView[]>([])
const loading = ref(false)
const flowsLoading = ref(false)
const flowTotal = ref(0)
const flowPage = ref(1)
const flowSize = ref(20)
const transferVisible = ref(false)
const targetWorkerId = ref<number>()
const transferCandidates = ref<WorkerCandidate[]>([])
const transferReason = ref('')
const records = ref<DispatchRecordView[]>([])
const recordsLoading = ref(false)
const reworkDispatchLoading = ref(false)
const attachments = ref<OrderAttachmentView[]>([])
const attachmentsLoading = ref(false)
const previewingFileId = ref<number>()
const previewVisible = ref(false)
const previewUrl = ref('')
const techDetailsOpen = ref<string[]>([])
const {
  ensureLoaded: ensureDirectoryLoaded,
  registerOrderWorker,
  registerRepairRecords,
  categoryLabel,
  locationLabel,
  campusLabel,
  reporterLabel,
  workerLabel,
  actorLabel
} = useOrderDirectoryLabels()
const currentUserId = computed(() => authStore.currentUser?.userId ?? 0)
const currentUserRoles = computed(() => authStore.currentUser?.roles ?? [])
const isAdmin = computed(() =>
  currentUserRoles.value.some((role: string) => role === 'LOGISTICS_ADMIN' || role === 'SYS_ADMIN')
)
const isReporterOwner = computed(
  () => !!order.value && order.value.reporterId === currentUserId.value
)
const hasEvaluation = ref(false)
const showEvaluateEntry = computed(
  () =>
    !!order.value &&
    isReporterOwner.value &&
    order.value.status === 'COMPLETED' &&
    !hasEvaluation.value
)
const showQualityEntry = computed(
  () =>
    !!order.value &&
    isAdmin.value &&
    ['TO_ACCEPT', 'REWORK', 'COMPLETED'].includes(order.value.status)
)

function goQualityWorkbench() {
  if (!order.value) return
  if (qualityOrigin.value) {
    router.push(qualityOrigin.value)
    return
  }
  router.push({
    path: '/quality/workbench',
    query: {
      orderId: String(order.value.id),
      source: 'm2-order-detail',
      returnTo: router.resolve({ path: `/m2/orders/${order.value.id}`, query: entryQuery.value }).fullPath,
      repairRound: String(order.value.repairRound)
    }
  })
}

const qualityOrigin = computed(() => m2DetailReturnPath(
  router, route.query, currentUserRoles.value, orderId.value
))
const listOrigin = computed(() => businessReturnPath(router, route.query.returnTo, currentUserRoles.value,
  ['m2-orders', 'sla-events', 'notification-center'], 'm2-order-detail'))
const backLabel = computed(() => {
  if (qualityOrigin.value) return '返回质量工作台'
  const name = listOrigin.value && router.resolve(listOrigin.value).name
  if (name === 'sla-events') return '返回超时预警'
  if (name === 'notification-center') return '返回消息中心'
  return '返回列表'
})

function backToOrigin() {
  const origin = qualityOrigin.value ?? listOrigin.value
  if (origin) {
    router.push(origin)
    return
  }
  const { returnTo: _returnTo, repairRound: _repairRound, ...listQuery } = entryQuery.value
  router.push({ path: '/m2/orders', query: listQuery })
}
const ATTACHMENT_TYPE_TEXT: Record<string, string> = {
  REPORT: '报修附件',
  REPAIR_BEFORE: '维修前',
  REPAIR_AFTER: '维修后',
  RESULT: '维修结果'
}

function attachmentTypeText(type: string) {
  return ATTACHMENT_TYPE_TEXT[type] ?? type
}

async function loadRecords() {
  const sequence = detailSequence
  if (!isAdmin.value) return
  recordsLoading.value = true
  try {
    const result = await listDispatchRecords(orderId.value)
    if (sequence === detailSequence) records.value = result
  } catch {
    if (sequence === detailSequence) records.value = []
  } finally {
    if (sequence === detailSequence) recordsLoading.value = false
  }
}

async function loadOrder(sequence: number) {
  loading.value = true
  try {
    const requestedId = orderId.value
    const detail = await getOrder(requestedId)
    if (sequence !== detailSequence) return
    if (detail.id !== requestedId) throw new Error('工单 ID 不一致')
    order.value = detail
    hasEvaluation.value = false
    if (detail.status === 'COMPLETED' && detail.reporterId === currentUserId.value && currentUserId.value > 0) {
      try {
        const evaluation = await getEvaluation(detail.id)
        if (sequence === detailSequence) hasEvaluation.value = evaluation !== null
      } catch {
        // 评价状态未知时保留评价入口，由 M4 工作台给出最终状态。
        if (sequence === detailSequence) hasEvaluation.value = false
      }
    }
  } catch (error) {
    if (sequence !== detailSequence) return
    order.value = undefined
    const status = (error as { response?: { status?: number } })?.response?.status
    detailError.value = status === 403 || status === 404
      ? '工单不存在、已失效或您无权查看'
      : '工单详情加载失败，请重试'
  } finally {
    if (sequence === detailSequence) loading.value = false
  }
}

async function loadFlows() {
  const sequence = detailSequence
  flowsLoading.value = true
  try {
    const result = await listOrderFlows(orderId.value, { page: flowPage.value, size: flowSize.value })
    if (sequence !== detailSequence) return
    flows.value = result.records
    flowTotal.value = result.total
  } finally {
    if (sequence === detailSequence) flowsLoading.value = false
  }
}

async function loadAttachments() {
  const sequence = detailSequence
  attachmentsLoading.value = true
  try {
    const result = await listOrderAttachments(orderId.value)
    if (sequence === detailSequence) attachments.value = result
  } catch {
    if (sequence === detailSequence) attachments.value = []
  } finally {
    if (sequence === detailSequence) attachmentsLoading.value = false
  }
}

async function previewAttachment(attachment: OrderAttachmentView) {
  previewingFileId.value = attachment.fileId
  previewVisible.value = true
  try {
    const blob = await downloadFileContent(attachment.fileId)
    revokePreview()
    previewUrl.value = URL.createObjectURL(blob)
  } finally {
    previewingFileId.value = undefined
  }
}

async function downloadAttachment(attachment: OrderAttachmentView) {
  previewingFileId.value = attachment.fileId
  try {
    const blob = await downloadFileContent(attachment.fileId)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `order-${attachment.orderId}-${attachment.type}-${attachment.fileId}`
    link.click()
    URL.revokeObjectURL(url)
  } finally {
    previewingFileId.value = undefined
  }
}

function revokePreview() {
  if (previewUrl.value) {
    URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

onBeforeUnmount(revokePreview)

async function loadRepairWorkerNames() {
  const sequence = detailSequence
  try {
    const repairRecords = await listOrderRepairRecords(orderId.value)
    if (sequence === detailSequence) registerRepairRecords(repairRecords)
  } catch {
    // 非阻塞辅助名称补全：失败时回退保留基础提示
  }
}

async function refresh() {
  const sequence = ++detailSequence
  detailError.value = ''
  if (!orderId.value) {
    loading.value = false
    detailError.value = '工单 ID 无效'
    return
  }
  await loadOrder(sequence)
  if (sequence !== detailSequence || !order.value) return
  registerOrderWorker(order.value)
  await Promise.allSettled([
    ensureDirectoryLoaded(),
    loadRepairWorkerNames(),
    loadFlows(),
    loadAttachments(),
    loadRecords()
  ])
}

async function cancel() {
  if (!order.value) return
  const { value } = await ElMessageBox.prompt('请填写撤销原因', '撤销工单', {
    inputPattern: /\S+/,
    inputErrorMessage: '撤销原因不能为空',
    inputType: 'textarea'
  })
  await cancelOrder(order.value.id, { expectedVersion: order.value.version, reason: value })
  ElMessage.success('工单已撤销')
  await refresh()
}

function goEdit() {
  if (!order.value) return
  router.push({
    path: `/m2/orders/${order.value.id}/edit`,
    query: { returnTo: router.resolve({ path: `/m2/orders/${order.value.id}`, query: entryQuery.value }).fullPath }
  })
}

async function resubmit() {
  if (!order.value) return
  const { value } = await ElMessageBox.prompt('请说明本次补充或修改的内容', '重新提交审核', {
    inputPattern: /\S+/,
    inputErrorMessage: '补充说明不能为空',
    inputType: 'textarea'
  })
  await resubmitOrder(order.value.id, { expectedVersion: order.value.version, reason: value })
  ElMessage.success('已重新提交审核')
  await refresh()
}

async function loadTransferCandidates() {
  if (!order.value) return
  try {
    transferCandidates.value = await listCandidates(order.value.categoryId, order.value.locationId)
  } catch {
    transferCandidates.value = []
  }
}

async function openTransfer() {
  transferVisible.value = true
  await loadTransferCandidates()
}

async function submitTransfer() {
  if (!order.value || !targetWorkerId.value) return ElMessage.warning('请选择目标维修人员')
  await transferOrder(order.value.id, order.value.version, targetWorkerId.value, transferReason.value || '管理员转派')
  ElMessage.success('转派成功')
  transferVisible.value = false
  targetWorkerId.value = undefined
  transferReason.value = ''
  await refresh()
}

async function redispatchRework() {
  if (!order.value) return
  await ElMessageBox.confirm('确认将该返修工单重新入队并按当前策略派单？', '返修重新派单', { type: 'warning' })
  reworkDispatchLoading.value = true
  try {
    const result = await redispatchAfterRework(order.value.id, order.value.version)
    if (result.assigned) {
      const worker = transferCandidates.value.find(w => w.workerId === result.workerId)
      ElMessage.success(`已重新派单给维修人员 ${worker?.displayName ?? `#${result.workerId}`}`)
    } else if (result.outcome === 'NO_CANDIDATE') {
      ElMessage.warning('暂无合格候选人，工单已回到待派单，请人工派单')
    } else {
      ElMessage.warning(`重新派单未完成：${result.outcome}`)
    }
    await refresh()
  } finally {
    reworkDispatchLoading.value = false
  }
}

watch(orderId, () => {
  order.value = undefined
  flows.value = []
  records.value = []
  attachments.value = []
  flowTotal.value = 0
  flowsLoading.value = false
  attachmentsLoading.value = false
  recordsLoading.value = false
  flowPage.value = 1
  techDetailsOpen.value = []
  refresh()
}, { immediate: true })
</script>

<template>
  <div v-loading="loading" class="detail-page">
    <el-result v-if="detailError" icon="warning" :title="detailError">
      <template #extra>
        <el-button @click="backToOrigin">{{ backLabel }}</el-button>
        <el-button v-if="orderId" type="primary" @click="refresh">重试</el-button>
      </template>
    </el-result>
    <el-card v-if="order" shadow="never">
      <template #header>
        <div class="header-row">
          <div>
            <span class="order-title">{{ order.title }}</span>
            <el-tag class="status-tag" :type="statusTag(order.status)">{{ statusText(order.status) }}</el-tag>
          </div>
          <div>
            <el-button @click="refresh">刷新</el-button>
            <el-button @click="backToOrigin">{{ backLabel }}</el-button>
          </div>
        </div>
      </template>

      <el-descriptions :column="3" border>
        <el-descriptions-item label="工单号">{{ order.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="优先级">{{ priorityText(order.priority) }}</el-descriptions-item>
        <el-descriptions-item label="维修轮次">第 {{ order.repairRound }} 轮</el-descriptions-item>
        <el-descriptions-item label="报修人">{{ order.reporterName ?? reporterLabel(order.reporterId) }}</el-descriptions-item>
        <el-descriptions-item label="维修人员">{{ order.worker?.displayName ?? workerLabel(order.workerId, order.worker?.userId) }}</el-descriptions-item>
        <el-descriptions-item label="故障类别">{{ categoryLabel(order.categoryId) }}</el-descriptions-item>
        <el-descriptions-item label="报修位置">{{ locationLabel(order.locationId) }}</el-descriptions-item>
        <el-descriptions-item label="所属校区">{{ campusLabel(order.campusId, order.locationId) }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ formatTime(order.createdAt) }}</el-descriptions-item>
        <el-descriptions-item label="当前阶段开始时间">
          {{ order.phaseStartedAt ? formatTime(order.phaseStartedAt) : '暂无记录' }}
        </el-descriptions-item>
        <el-descriptions-item :label="deadlineLabelForStatus(order.status)">
          {{ formatOrderDeadline(order.deadline, order.status) }}
        </el-descriptions-item>
        <el-descriptions-item label="故障描述" :span="3">{{ order.description || '无' }}</el-descriptions-item>
      </el-descriptions>

      <el-collapse v-model="techDetailsOpen" class="tech-collapse">
        <el-collapse-item title="技术详情" name="technical">
          <el-descriptions :column="3" size="small" border>
            <el-descriptions-item label="当前版本号">v{{ order.version }}</el-descriptions-item>
            <el-descriptions-item label="内部工单 ID">{{ order.id }}</el-descriptions-item>
            <el-descriptions-item label="报修人 ID">{{ order.reporterId }}</el-descriptions-item>
            <el-descriptions-item label="维修人员档案 ID">{{ order.workerId ?? '--' }}</el-descriptions-item>
            <el-descriptions-item label="故障类别 ID">{{ order.categoryId }}</el-descriptions-item>
            <el-descriptions-item label="位置 ID">{{ order.locationId }}</el-descriptions-item>
            <el-descriptions-item label="校区 ID">{{ order.campusId ?? '--' }}</el-descriptions-item>
          </el-descriptions>
        </el-collapse-item>
      </el-collapse>

      <div class="order-actions">
        <el-button v-if="showEvaluateEntry" type="success" @click="goQualityWorkbench">服务评价</el-button>
        <el-button v-if="showQualityEntry" type="primary" plain @click="goQualityWorkbench">
          查看验收与评价
        </el-button>
        <el-button
          v-if="isReporterOwner && ['PENDING_REVIEW', 'NEED_INFO', 'TO_ASSIGN'].includes(order.status)"
          type="danger"
          plain
          @click="cancel"
        >撤销工单</el-button>
        <el-button v-if="isReporterOwner && order.status === 'NEED_INFO'" type="primary" plain @click="goEdit">编辑工单</el-button>
        <el-button v-if="isReporterOwner && order.status === 'NEED_INFO'" type="primary" @click="resubmit">补充资料并重新提交</el-button>
        <el-button v-if="isAdmin && order.status === 'PENDING_REVIEW'" type="warning" plain @click="router.push('/m2/review')">前往审核</el-button>
        <el-button v-if="isAdmin && order.status === 'TO_ASSIGN'" type="primary" @click="router.push('/m2/dispatch')">前往派单</el-button>
        <el-button v-if="isAdmin && order.status === 'PROCESSING'" type="warning" plain @click="openTransfer">管理员转派</el-button>
        <el-button
          v-if="isAdmin && order.status === 'REWORK'"
          type="primary"
          :loading="reworkDispatchLoading"
          @click="redispatchRework"
        >返修重新派单</el-button>
      </div>
    </el-card>

    <el-card v-if="order" shadow="never">
      <template #header><span>附件</span></template>
      <el-table v-loading="attachmentsLoading" :data="attachments" size="small" empty-text="暂无附件">
        <el-table-column label="附件编号" width="110">
          <template #default="{ row }">#{{ row.fileId }}</template>
        </el-table-column>
        <el-table-column label="类型" width="120">
          <template #default="{ row }">{{ attachmentTypeText(row.type) }}</template>
        </el-table-column>
        <el-table-column prop="repairRound" label="轮次" width="90" />
        <el-table-column label="上传时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" min-width="160">
          <template #default="{ row }">
            <el-button link type="primary" :loading="previewingFileId === row.fileId" @click="previewAttachment(row)">
              预览
            </el-button>
            <el-button link type="primary" :loading="previewingFileId === row.fileId" @click="downloadAttachment(row)">
              下载
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <QualityActionPanel
      v-if="order"
      :order-id="order.id"
      :status="order.status"
      :version="order.version"
      :repair-round="order.repairRound"
      :reporter-id="order.reporterId"
      :current-user-id="currentUserId"
      :current-user-roles="currentUserRoles"
      @state-changed="refresh"
    />

    <el-card v-if="order && isAdmin" shadow="never">
      <template #header><span>派单评分明细</span></template>
      <el-table
        v-loading="recordsLoading"
        :data="records"
        size="small"
        empty-text="暂无派单记录"
      >
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="dispatchMode" label="方式" width="110" />
        <el-table-column prop="strategy" label="策略" width="120" />
        <el-table-column prop="candidateCount" label="候选数" width="90" />
        <el-table-column label="派给" min-width="140">
          <template #default="{ row }">{{ workerLabel(row.workerId) }}</template>
        </el-table-column>
        <el-table-column prop="outcome" label="结果" width="130" />
        <el-table-column
          prop="scoreDetail"
          label="评分明细 · workerId=总分(距离/负载/技能/质量)"
          min-width="320"
          show-overflow-tooltip
        />
      </el-table>
    </el-card>

    <el-card v-if="order" shadow="never">
      <template #header><span>状态流转时间线</span></template>
      <el-timeline v-loading="flowsLoading">
        <el-timeline-item
          v-for="flow in flows"
          :key="flow.id"
          :timestamp="formatTime(flow.occurredAt)"
          placement="top"
        >
          <el-card shadow="never">
            <div class="flow-title">
              <strong>{{ flowActionText(flow.action) }}</strong>
              <el-tag size="small" type="info">第 {{ flow.repairRound }} 轮 · v{{ flow.version }}</el-tag>
            </div>
            <div class="flow-line">
              {{ statusText(flow.fromStatus) }} → {{ statusText(flow.toStatus) }}
            </div>
            <div class="flow-meta">
              操作人：{{ flow.actorName ?? actorLabel(flow.actorUserId) }}
              <span v-if="flow.oldWorkerId || flow.newWorkerId">
                · 维修人员：{{ flow.oldWorkerName ?? (flow.oldWorkerId != null ? workerLabel(flow.oldWorkerId) : '-') }} → {{ flow.newWorkerName ?? (flow.newWorkerId != null ? workerLabel(flow.newWorkerId) : '-') }}
              </span>
            </div>
            <div v-if="flow.reason" class="flow-reason">{{ flow.reason }}</div>
          </el-card>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-if="!flowsLoading && flows.length === 0" description="暂无流转记录" />
      <el-pagination
        v-model:current-page="flowPage"
        v-model:page-size="flowSize"
        class="pager"
        layout="total, prev, pager, next"
        :total="flowTotal"
        @current-change="loadFlows"
      />
    </el-card>

    <el-dialog
      v-model="previewVisible"
      title="附件预览"
      width="720px"
      @closed="revokePreview"
    >
      <div v-loading="!!previewingFileId" class="preview-box">
        <img v-if="previewUrl" :src="previewUrl" class="preview-image" alt="附件预览" />
      </div>
    </el-dialog>

    <el-dialog v-model="transferVisible" title="管理员转派" width="480px">
      <el-form label-width="120px">
        <el-form-item label="目标维修人员" required>
          <el-select v-model="targetWorkerId" placeholder="请选择维修人员" style="width: 100%">
            <el-option v-for="w in transferCandidates" :key="w.workerId" :label="`${w.displayName ?? `维修员#${w.workerId}`}`" :value="w.workerId" />
          </el-select>
        </el-form-item>
        <el-form-item label="转派原因">
          <el-input v-model="transferReason" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferVisible = false">取消</el-button>
        <el-button type="primary" @click="submitTransfer">确认转派</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.detail-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.order-title {
  font-size: 18px;
  font-weight: 600;
}

.status-tag {
  margin-left: 12px;
}

.order-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
}

.tech-collapse {
  margin-top: 12px;
}

.flow-title {
  display: flex;
  align-items: center;
  gap: 12px;
}

.flow-line {
  margin-top: 8px;
  color: #303133;
}

.flow-meta,
.flow-reason {
  margin-top: 6px;
  color: #909399;
  font-size: 13px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}

.preview-box {
  display: flex;
  justify-content: center;
  min-height: 120px;
}

.preview-image {
  max-width: 100%;
  max-height: 60vh;
  object-fit: contain;
}
</style>
