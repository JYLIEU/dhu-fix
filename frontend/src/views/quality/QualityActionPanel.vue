<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getEvaluation,
  listAcceptances,
  type AcceptanceRecord,
  type EvaluationRecord
} from '@/api/evaluation'
import { urgeOrder } from '@/api/notification'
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
const evaluation = ref<EvaluationRecord | null>(null)
const evaluationError = ref<string | null>(null)
const evaluationLoaded = ref(false)
let loadSeq = 0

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

const roleGuidance = computed(() => {
  if (isReporterOwner.value) {
    if (props.status === 'TO_ACCEPT') {
      return '维修人员已完成处理，请核实维修效果后选择验收通过或申请返修。'
    }
    if (props.status === 'COMPLETED' && evaluationLoaded.value && !evaluationError.value && !evaluation.value) {
      return '工单已验收完成，欢迎对本次维修服务进行评分与反馈。'
    }
    if (showUrge.value) {
      return '若工单处理进度较慢，您可发起催办提醒（30 分钟内限催办 1 次）。'
    }
    return '您可在此查看本工单的各轮验收历史与服务评价记录。'
  }
  if (isAdmin(props.currentUserRoles)) {
    return '当前为管理视角：可查看该工单各轮验收与评价记录，协助跟进返修协调。'
  }
  if (props.currentUserRoles.includes('WORKER')) {
    return '当前为维修人员视角：可查看本工单的验收结论、返修要求及服务评价，验收与评价由报修人操作。'
  }
  return '当前为只读视图，仅报修本人可发起催办、验收确认或服务评价。'
})

async function loadQualityData() {
  if (!props.orderId) return
  const seq = ++loadSeq
  loading.value = true
  acceptancesError.value = null
  evaluationError.value = null
  evaluationLoaded.value = false
  try {
    const [accResult, evalResult] = await Promise.allSettled([
      listAcceptances(props.orderId),
      props.status === 'COMPLETED' ? getEvaluation(props.orderId) : Promise.resolve(null)
    ])
    if (seq !== loadSeq) return

    if (accResult.status === 'fulfilled') {
      acceptances.value = accResult.value
    } else {
      acceptances.value = []
      acceptancesError.value = '验收历史加载失败，请重试'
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
watch(
  () => props.orderId,
  () => {
    urgeCooldown.value = false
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
</style>
