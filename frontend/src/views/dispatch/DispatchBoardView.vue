<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listOrders, type OrderView } from '@/api/orders'
import {
  autoAssign,
  batchAutoAssign,
  claimOrder,
  getDispatchConfig,
  listCandidates,
  manualAssign,
  updateDispatchStrategy,
  type DispatchConfig,
  type DispatchResult,
  type WorkerCandidate
} from '@/api/dispatch'
import { formatTime, priorityText } from '@/utils/m2Formatters'

const loading = ref(false)
const orders = ref<OrderView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const selected = ref<OrderView>()
const selectedRows = ref<OrderView[]>([])
const config = ref<DispatchConfig>()
const strategy = ref<DispatchConfig['strategy']>('WEIGHTED')
const configSaving = ref(false)
const manualVisible = ref(false)
const candidates = ref<WorkerCandidate[]>([])
const candidatesLoading = ref(false)
const targetWorkerId = ref<number>()

const selectedText = computed(() => selected.value ? `${selected.value.orderNo} · ${selected.value.title}` : '请先在下方选择一张待派单工单')

async function load() {
  loading.value = true
  try {
    const result = await listOrders({ status: 'TO_ASSIGN', page: page.value, size: size.value })
    orders.value = result.records
    total.value = result.total
    if (selected.value && !orders.value.some((item) => item.id === selected.value?.id)) {
      selected.value = undefined
    }
  } finally {
    loading.value = false
  }
}

async function loadConfig() {
  config.value = await getDispatchConfig()
  strategy.value = config.value.strategy
}

function selectRow(row: OrderView) {
  selected.value = row
}

function showResult(result: DispatchResult) {
  const messages: Record<string, string> = {
    ASSIGNED: `派单成功，维修人员ID：${result.workerId ?? '-'}`,
    NO_CANDIDATE: '暂无满足技能、区域和容量条件的候选人',
    CONFLICT: '工单已被其他操作处理，请刷新后重试',
    ALREADY_ACCEPTED: '工单已接单或版本已变化',
    MAX_RETRY_EXCEEDED: '已达到连续超时重派上限'
  }
  const message = messages[result.outcome] ?? result.outcome
  if (result.assigned) ElMessage.success(message)
  else ElMessage.warning(message)
}

async function runAutoAssign() {
  if (!selected.value) return ElMessage.warning('请先选择工单')
  await ElMessageBox.confirm(`确认自动派单：${selected.value.orderNo}？`, '自动派单', { type: 'warning' })
  const result = await autoAssign(selected.value.id, selected.value.version)
  showResult(result)
  await load()
}

async function runBatchAssign() {
  if (!selectedRows.value.length) return ElMessage.warning('请先勾选需要批量派单的工单')
  await ElMessageBox.confirm(`确认对选中的 ${selectedRows.value.length} 张工单执行自动派单？`, '批量派单', { type: 'warning' })
  const results = await batchAutoAssign(selectedRows.value.map((item) => ({
    orderId: item.id,
    expectedVersion: item.version
  })))
  const successCount = results.filter((item) => item.success).length
  const detail = results.map((item) => `工单 ${item.orderId}：${item.outcome}${item.message ? `（${item.message}）` : ''}`).join('\n')
  await ElMessageBox.alert(detail, `批量派单完成：成功 ${successCount} / ${results.length}`, {
    confirmButtonText: '知道了'
  })
  await load()
}

async function openManual() {
  if (!selected.value) return ElMessage.warning('请先选择工单')
  manualVisible.value = true
  candidatesLoading.value = true
  targetWorkerId.value = undefined
  try {
    candidates.value = await listCandidates(selected.value.categoryId, selected.value.locationId)
  } finally {
    candidatesLoading.value = false
  }
}

async function submitManual() {
  if (!selected.value || !targetWorkerId.value) return ElMessage.warning('请选择目标维修人员')
  const result = await manualAssign(selected.value.id, selected.value.version, targetWorkerId.value, '调度中心人工派单')
  showResult(result)
  manualVisible.value = false
  await load()
}

async function runClaim() {
  if (!selected.value) return ElMessage.warning('请先选择工单')
  const result = await claimOrder(selected.value.id, selected.value.version)
  showResult(result)
  await load()
}

async function saveStrategy() {
  configSaving.value = true
  try {
    config.value = await updateDispatchStrategy(strategy.value)
    ElMessage.success('派单策略已更新')
  } finally {
    configSaving.value = false
  }
}

onMounted(() => Promise.all([load(), loadConfig()]))
</script>

<template>
  <div class="dispatch-page">
    <el-card shadow="never" class="config-card">
      <template #header><span>当前派单策略</span></template>
      <el-form inline>
        <el-form-item label="策略">
          <el-select v-model="strategy" style="width: 220px">
            <el-option label="轮询（最久未派单优先）" value="ROUND_ROBIN" />
            <el-option label="最小负载" value="LEAST_LOAD" />
            <el-option label="加权综合评分" value="WEIGHTED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="configSaving" @click="saveStrategy">保存策略</el-button>
        </el-form-item>
        <el-form-item v-if="config" label="配置版本">
          <el-tag>v{{ config.version }}</el-tag>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="header-row">
          <span>待派单工单</span>
          <el-button type="primary" plain @click="load">刷新</el-button>
        </div>
      </template>

      <el-alert :title="selectedText" type="info" :closable="false" class="selected-alert" />
      <div class="actions">
        <el-button type="primary" :disabled="!selected" @click="runAutoAssign">自动派单</el-button>
        <el-button type="primary" plain :disabled="!selectedRows.length" @click="runBatchAssign">批量派单</el-button>
        <el-button type="success" :disabled="!selected" @click="openManual">人工派单</el-button>
        <el-button type="warning" plain :disabled="!selected" @click="runClaim">抢单</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="orders"
        border
        highlight-current-row
        @current-change="selectRow"
        @selection-change="(rows: OrderView[]) => selectedRows = rows"
      >
        <el-table-column type="selection" width="50" />
        <el-table-column prop="orderNo" label="工单号" min-width="190" />
        <el-table-column prop="title" label="故障标题" min-width="180" show-overflow-tooltip />
        <el-table-column label="优先级" width="90">
          <template #default="{ row }">{{ priorityText(row.priority) }}</template>
        </el-table-column>
        <el-table-column prop="categoryId" label="类别ID" width="90" />
        <el-table-column prop="locationId" label="位置ID" width="90" />
        <el-table-column prop="repairRound" label="轮次" width="70" />
        <el-table-column prop="version" label="版本" width="70" />
        <el-table-column label="SLA 截止" min-width="165">
          <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        class="pager"
        layout="total, prev, pager, next"
        :total="total"
        @current-change="load"
      />
    </el-card>

    <el-dialog v-model="manualVisible" title="人工派单" width="760px">
      <el-alert title="候选人已按技能、服务区域、在岗状态和剩余容量筛选" type="info" :closable="false" />
      <el-table v-loading="candidatesLoading" :data="candidates" border class="candidate-table" highlight-current-row @current-change="(row: WorkerCandidate) => targetWorkerId = row?.workerId">
        <el-table-column label="选择" width="70">
          <template #default="{ row }">
            <el-radio v-model="targetWorkerId" :value="row.workerId"><span /></el-radio>
          </template>
        </el-table-column>
        <el-table-column prop="workerId" label="人员ID" width="90" />
        <el-table-column label="负载" width="100">
          <template #default="{ row }">{{ row.activeCount }} / {{ row.capacity }}</template>
        </el-table-column>
        <el-table-column prop="proficiency" label="技能分" width="90" />
        <el-table-column prop="qualityScore" label="质量分" width="90" />
        <el-table-column label="距离" min-width="120">
          <template #default="{ row }">{{ row.distanceMeters == null ? '未知（中性评分）' : `${row.distanceMeters} 米` }}</template>
        </el-table-column>
        <el-table-column label="最近派单" min-width="165">
          <template #default="{ row }">{{ formatTime(row.lastAssignedAt) }}</template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!candidatesLoading && candidates.length === 0" description="暂无可用候选人" />
      <template #footer>
        <el-button @click="manualVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!targetWorkerId" @click="submitManual">确认派单</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.dispatch-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.selected-alert {
  margin-bottom: 12px;
}

.actions {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}

.candidate-table {
  margin-top: 12px;
}
</style>
