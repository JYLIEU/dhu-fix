<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getEvaluation,
  listAcceptances,
  listOrderAttachments,
  listOrderRepairRecords,
  type AcceptanceRecord,
  type EvaluationRecord,
  type QualityAttachment,
  type RepairRecordView
} from '@/api/evaluation'
import { urgeOrder } from '@/api/notification'
import { useQualityAttachments } from '@/composables/useQualityAttachments'
import {
  canReporterEvaluate,
  canReporterInspect,
  canReporterUrge,
  formatOrderStatus,
  formatShanghaiTime,
  isAdmin
} from '@/utils/m4Formatters'
import InspectionModal from './InspectionModal.vue'
import EvaluationModal from './EvaluationModal.vue'
import ReworkTimeline from './ReworkTimeline.vue'

/**
 * 供 M2 工单详情页嵌入的质量控制插槽组件（符合开发指南 §6.6 Props/Emit 契约）。
 */
const props = defineProps<{
  orderId: number
  status: string
  version: number
  repairRound: number
  reporterId: number
  currentUserId: number
  currentUserRoles: string[]
}>()

const emit = defineEmits<{
  (e: 'state-changed', passed?: boolean): void
  (e: 'conflict-refresh'): void
}>()

const loading = ref(false)
const urging = ref(false)
const urgeCooldown = ref(false)
const inspectVisible = ref(false)
const evalVisible = ref(false)
const acceptances = ref<AcceptanceRecord[]>([])
const acceptancesError = ref<string | null>(null)
const repairRecords = ref<RepairRecordView[]>([])
const repairRecordsError = ref<string | null>(null)
const attachments = ref<QualityAttachment[]>([])
const attachmentsError = ref<string | null>(null)
const evaluation = ref<EvaluationRecord | null>(null)
const evaluationError = ref<string | null>(null)
const evaluationLoaded = ref(false)
let loadSeq = 0

const {
  getAttachmentState,
  isDownloading,
  previewVisible,
  previewAttachment,
  previewUrl,
  previewLoading,
  previewError,
  syncAttachments,
  retryAttachment,
  openPreview,
  retryPreview,
  closePreview,
  downloadAttachment,
  reset: resetAttachments,
  dispose: disposeAttachments
} = useQualityAttachments()

const previewTitle = computed(() => {
  const att = previewAttachment.value
  if (!att) return '现场附件预览'
  const label = ATTACHMENT_TYPE_LABELS[att.type] ?? att.type
  return `第 ${att.repairRound} 轮 · ${label}（文件 #${att.fileId}）`
})

const statusMeta = computed(() => formatOrderStatus(props.status))

const isReporterOwner = computed(() => props.reporterId === props.currentUserId)
const showUrge = computed(() => canReporterUrge(props.status, props.reporterId, props.currentUserId))
const showInspect = computed(() => canReporterInspect(props.status, props.reporterId, props.currentUserId))
const showEvaluate = computed(
  () =>
    evaluationLoaded.value &&
    !evaluationError.value &&
    canReporterEvaluate(props.status, props.reporterId, props.currentUserId, evaluation.value !== null)
)

const PROGRESS_LABELS: Record<string, string> = {
  INSPECTING: '现场勘察中',
  WAITING_MATERIAL: '等待领料',
  PROCESSING: '维修施工中'
}

const ATTACHMENT_TYPE_LABELS: Record<string, string> = {
  REPORT: '报修现场图',
  REPAIR_BEFORE: '维修前照片',
  REPAIR_AFTER: '维修后照片',
  RESULT: '处理结果附件'
}

const groupedRounds = computed(() => {
  const roundNums = new Set<number>()
  for (const rec of repairRecords.value) {
    roundNums.add(rec.repairRound)
  }
  for (const att of attachments.value) {
    roundNums.add(att.repairRound)
  }
  return Array.from(roundNums)
    .sort((a, b) => a - b)
    .map((round) => {
      const record = repairRecords.value.find((r) => r.repairRound === round) ?? null
      const roundAttachments = attachments.value.filter((a) => a.repairRound === round)
      return {
        round,
        record,
        attachments: roundAttachments
      }
    })
})

const roleGuidance = computed(() => {
  if (isReporterOwner.value) {
    if (props.status === 'TO_ACCEPT') {
      return '维修人员已完成处理，请核实维修记录、现场照片与效果后选择验收通过或申请返修。'
    }
    if (props.status === 'COMPLETED' && evaluationLoaded.value && !evaluationError.value && !evaluation.value) {
      return '工单已验收完成，欢迎对本次维修服务进行评分与反馈。'
    }
    if (showUrge.value) {
      return '若工单处理进度较慢，您可发起催办提醒（30 分钟内限催办 1 次）。'
    }
    return '您可在此查看本工单的各轮维修记录、验收历史与服务评价记录。'
  }
  if (isAdmin(props.currentUserRoles)) {
    return '当前为管理视角：可查看该工单各轮维修记录、验收与评价记录，协助跟进返修协调。'
  }
  if (props.currentUserRoles.includes('WORKER')) {
    return '当前为维修人员视角：可查看本工单的维修历史、验收结论及服务评价，验收与评价由报修人操作。'
  }
  return '当前为只读视图，仅报修本人可发起催办、验收确认或服务评价。'
})

async function loadQualityData() {
  if (!props.orderId) return
  const seq = ++loadSeq
  loading.value = true
  acceptancesError.value = null
  repairRecordsError.value = null
  attachmentsError.value = null
  evaluationError.value = null
  evaluationLoaded.value = false
  try {
    const [accResult, recResult, attResult, evalResult] = await Promise.allSettled([
      listAcceptances(props.orderId),
      listOrderRepairRecords(props.orderId),
      listOrderAttachments(props.orderId),
      props.status === 'COMPLETED' ? getEvaluation(props.orderId) : Promise.resolve(null)
    ])
    if (seq !== loadSeq) return

    if (accResult.status === 'fulfilled') {
      acceptances.value = accResult.value
    } else {
      acceptances.value = []
      acceptancesError.value = '验收历史加载失败，请重试'
    }

    if (recResult.status === 'fulfilled') {
      repairRecords.value = recResult.value
    } else {
      repairRecords.value = []
      repairRecordsError.value = '维修记录加载失败，请重试'
    }

    if (attResult.status === 'fulfilled') {
      attachments.value = attResult.value
      void syncAttachments(props.orderId, attResult.value)
    } else {
      attachments.value = []
      attachmentsError.value = '附件授权信息加载失败，请重试'
      resetAttachments()
    }

    if (evalResult.status === 'fulfilled') {
      evaluation.value = evalResult.value
      evaluationLoaded.value = true
    } else {
      evaluation.value = null
      evaluationLoaded.value = false
      evaluationError.value = '服务评价加载失败，暂不可确认评价状态，请重试'
    }
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

async function handleUrge() {
  if (urging.value || urgeCooldown.value) return
  urging.value = true
  try {
    await urgeOrder(props.orderId)
    urgeCooldown.value = true
    ElMessage.success('已向当前处理人发送催办提醒，30 分钟内限催办 1 次')
  } catch (err: unknown) {
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 429) {
      urgeCooldown.value = true
    }
  } finally {
    urging.value = false
  }
}

function onInspectionSubmitted(passed: boolean) {
  loadQualityData()
  emit('state-changed', passed)
}

function onEvaluationSubmitted() {
  loadQualityData()
}

function onConflictRefresh() {
  loadQualityData()
  emit('conflict-refresh')
  emit('state-changed')
}

onMounted(loadQualityData)
onBeforeUnmount(disposeAttachments)
watch(
  () => props.orderId,
  () => {
    urgeCooldown.value = false
    resetAttachments()
  }
)
watch(() => [props.orderId, props.status, props.version], loadQualityData)
</script>

<template>
  <div class="quality-action-panel">
    <el-card shadow="never" class="action-bar-card">
      <div class="bar-row">
        <div class="status-summary">
          <span>当前状态：</span>
          <el-tag :type="statusMeta.tagType">{{ statusMeta.label }}</el-tag>
          <span class="round-chip">第 {{ repairRound }} 轮维修</span>
        </div>

        <div class="action-buttons">
          <el-button
            v-if="showUrge"
            type="warning"
            plain
            :loading="urging"
            :disabled="urgeCooldown"
            @click="handleUrge"
          >
            {{ urgeCooldown ? '30 分钟内已催办' : '催办进度' }}
          </el-button>

          <el-button v-if="showInspect" type="primary" @click="inspectVisible = true">
            确认验收 / 申请返修
          </el-button>

          <el-button v-if="showEvaluate" type="success" @click="evalVisible = true">
            评价本次服务
          </el-button>

          <el-tag v-if="evaluation" type="success" effect="plain">
            已完成评价（综合 {{ evaluation.avgScore }} 分）
          </el-tag>
        </div>
      </div>

      <div class="role-guidance">{{ roleGuidance }}</div>

      <el-alert
        v-if="evaluationError"
        type="error"
        show-icon
        :closable="false"
        :title="evaluationError"
        style="margin-top: 12px"
      >
        <template #default>
          <el-button type="primary" link @click="loadQualityData">重新加载</el-button>
        </template>
      </el-alert>

      <div v-if="evaluation" class="eval-readonly">
        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="响应速度">{{ evaluation.speedScore }} 分</el-descriptions-item>
          <el-descriptions-item label="服务态度">{{ evaluation.attitudeScore }} 分</el-descriptions-item>
          <el-descriptions-item label="维修质量">{{ evaluation.qualityScore }} 分</el-descriptions-item>
          <el-descriptions-item label="评价内容" :span="2">
            {{ evaluation.content || '未填写文字评价' }}
          </el-descriptions-item>
          <el-descriptions-item label="评价时间">
            {{ formatShanghaiTime(evaluation.createdAt) }}
          </el-descriptions-item>
        </el-descriptions>
      </div>
    </el-card>

    <el-card shadow="never" class="repair-records-card">
      <template #header>
        <div class="header-row">
          <span>维修记录与现场照片</span>
          <el-tag size="small" type="info">共 {{ groupedRounds.length }} 轮记录</el-tag>
        </div>
      </template>

      <el-skeleton v-if="loading" :rows="3" animated />
      <template v-else>
        <el-alert
          v-if="repairRecordsError"
          type="error"
          show-icon
          :closable="false"
          :title="repairRecordsError"
          style="margin-bottom: 12px"
        >
          <template #default>
            <el-button type="primary" link @click="loadQualityData">重试</el-button>
          </template>
        </el-alert>

        <el-alert
          v-if="attachmentsError"
          type="warning"
          show-icon
          :closable="false"
          :title="attachmentsError"
          style="margin-bottom: 12px"
        >
          <template #default>
            <el-button type="primary" link @click="loadQualityData">重试</el-button>
          </template>
        </el-alert>

        <el-empty
          v-if="!repairRecordsError && groupedRounds.length === 0"
          description="暂无维修过程记录与现场附件"
          :image-size="64"
        />

        <div v-else class="rounds-list">
          <div v-for="item in groupedRounds" :key="item.round" class="round-block">
            <div class="round-block-head">
              <strong>第 {{ item.round }} 轮维修</strong>
              <el-tag v-if="item.record" size="small" effect="plain">
                {{ PROGRESS_LABELS[item.record.progress] ?? item.record.progress }}
              </el-tag>
            </div>

            <el-descriptions v-if="item.record" :column="2" size="small" border style="margin-bottom: 10px">
              <el-descriptions-item label="维修人员档案 ID">
                #{{ item.record.workerId }}（业务档案编号）
              </el-descriptions-item>
              <el-descriptions-item label="维修时段">
                {{ formatShanghaiTime(item.record.startedAt) }} ~
                {{ item.record.finishedAt ? formatShanghaiTime(item.record.finishedAt) : '进行中' }}
              </el-descriptions-item>
              <el-descriptions-item label="故障诊断">
                {{ item.record.diagnosis || '未填写诊断说明' }}
              </el-descriptions-item>
              <el-descriptions-item label="处理措施">
                {{ item.record.measures || '未填写处理措施' }}
              </el-descriptions-item>
            </el-descriptions>

            <div v-if="item.attachments.length > 0" class="attachment-grid">
              <div v-for="att in item.attachments" :key="att.id" class="attachment-item">
                <div class="attachment-meta">
                  <el-tag size="small" type="info" effect="plain">
                    {{ ATTACHMENT_TYPE_LABELS[att.type] ?? att.type }}
                  </el-tag>
                  <span class="file-id">文件 #{{ att.fileId }}</span>
                </div>

                <template v-if="att.accessStatus === 'READY'">
                  <div class="attachment-preview-box">
                    <img
                      v-if="getAttachmentState(att.id).status === 'loaded' && getAttachmentState(att.id).blobUrl"
                      :src="getAttachmentState(att.id).blobUrl!"
                      :alt="`${ATTACHMENT_TYPE_LABELS[att.type] ?? att.type} #${att.fileId}`"
                      class="attachment-thumb clickable"
                      @click="openPreview(att)"
                    />
                    <div
                      v-else-if="getAttachmentState(att.id).status === 'error'"
                      class="attachment-state error attachment-error-box"
                    >
                      <span class="error-text">{{ getAttachmentState(att.id).errorMessage || '图片加载失败' }}</span>
                      <el-button type="primary" link size="small" @click="retryAttachment(att)">重试</el-button>
                    </div>
                    <div v-else class="attachment-state">图片加载中...</div>
                  </div>
                  <div class="attachment-actions">
                    <el-button type="primary" link size="small" @click="openPreview(att)">预览大图</el-button>
                    <el-button
                      type="primary"
                      link
                      size="small"
                      :loading="isDownloading(att.id)"
                      @click="downloadAttachment(att)"
                    >
                      下载
                    </el-button>
                  </div>
                </template>

                <div v-else class="attachment-blocked">
                  <el-tag size="small" type="warning">{{ att.accessStatus }}</el-tag>
                  <div class="blocked-msg">
                    {{ att.errorMessage || '附件暂不可访问，需服务端文件授权' }}
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </template>
    </el-card>

    <ReworkTimeline
      :records="acceptances"
      :loading="loading"
      :error="acceptancesError"
      :current-round="repairRound"
      @retry="loadQualityData"
    />

    <InspectionModal
      v-model:visible="inspectVisible"
      :order-id="orderId"
      :expected-version="version"
      :repair-round="repairRound"
      @submitted="onInspectionSubmitted"
      @conflict-refresh="onConflictRefresh"
    />

    <EvaluationModal
      v-model:visible="evalVisible"
      :order-id="orderId"
      @submitted="onEvaluationSubmitted"
      @conflict-refresh="onConflictRefresh"
    />

    <el-dialog
      v-model="previewVisible"
      :title="previewTitle"
      width="720px"
      @closed="closePreview"
    >
      <div class="preview-dialog-body">
        <div v-if="previewLoading" class="preview-state">大图加载中...</div>
        <div v-else-if="previewError" class="preview-state error">
          <span>{{ previewError }}</span>
          <el-button v-if="previewAttachment" type="primary" link @click="retryPreview">重试</el-button>
        </div>
        <img
          v-else-if="previewUrl"
          :src="previewUrl"
          :alt="previewTitle"
          class="preview-dialog-image"
        />
      </div>
      <template #footer>
        <el-button
          v-if="previewAttachment"
          type="primary"
          :loading="isDownloading(previewAttachment.id)"
          @click="downloadAttachment(previewAttachment)"
        >
          下载
        </el-button>
        <el-button @click="closePreview">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.quality-action-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.bar-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.status-summary {
  display: flex;
  align-items: center;
  gap: 8px;
}
.round-chip {
  color: #606266;
  font-size: 13px;
}
.role-guidance {
  margin-top: 10px;
  font-size: 13px;
  color: #606266;
}
.action-buttons {
  display: flex;
  align-items: center;
  gap: 8px;
}
.eval-readonly {
  margin-top: 16px;
}
.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.rounds-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.round-block {
  padding: 12px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fafafa;
}
.round-block-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.attachment-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.attachment-item {
  width: 210px;
  padding: 8px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #fff;
}
.attachment-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}
.file-id {
  font-size: 12px;
  color: #909399;
}
.attachment-thumb {
  width: 100%;
  height: 120px;
  border-radius: 4px;
  object-fit: cover;
  display: block;
}
.attachment-thumb.clickable {
  cursor: pointer;
}
.attachment-preview-box {
  width: 100%;
  height: 120px;
  border-radius: 4px;
  overflow: hidden;
  background: #f5f7fa;
}
.attachment-state {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  padding: 6px;
  font-size: 12px;
  color: #909399;
  background: #f5f7fa;
  text-align: center;
}
.attachment-state.error {
  color: #f56c6c;
}
.attachment-error-box {
  flex-direction: column;
  gap: 4px;
}
.error-text {
  line-height: 1.3;
  word-break: break-word;
}
.attachment-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 6px;
}
.preview-dialog-body {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 220px;
  background: #f5f7fa;
  border-radius: 6px;
  padding: 12px;
}
.preview-dialog-image {
  max-width: 100%;
  max-height: 65vh;
  object-fit: contain;
}
.preview-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: #909399;
}
.preview-state.error {
  color: #f56c6c;
}
.attachment-blocked {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  border-radius: 4px;
  background: #fdf6ec;
}
.blocked-msg {
  font-size: 12px;
  color: #b88230;
  line-height: 1.4;
}
</style>
