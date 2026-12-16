<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listOperationLogs, type OperationLogItem } from '@/api/audit'
import {
  AUDIT_ACTION_OPTIONS,
  AUDIT_OUTCOME_OPTIONS,
  formatAuditAction,
  formatAuditOutcome,
  formatAuditTarget,
  formatShanghaiTime,
  shanghaiPickerTimeToUtc
} from '@/utils/m4Formatters'

const loading = ref(false)
const loadError = ref<string | null>(null)
const total = ref(0)
const records = ref<OperationLogItem[]>([])
const drawerVisible = ref(false)
const activeItem = ref<OperationLogItem | null>(null)
const technicalPanels = ref<string[]>([])
const route = useRoute()
let loadSeq = 0

const query = reactive({
  actorUserId: undefined as number | undefined,
  action: '',
  outcome: '',
  traceId: typeof route.query.traceId === 'string' ? route.query.traceId : '',
  timeRange: [] as string[],
  page: 1,
  size: 20
})

async function fetchLogs() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const startTime = shanghaiPickerTimeToUtc(query.timeRange?.[0])
    const endTime = shanghaiPickerTimeToUtc(query.timeRange?.[1])
    const res = await listOperationLogs({
      actorUserId: query.actorUserId,
      action: query.action || undefined,
      outcome: query.outcome || undefined,
      traceId: query.traceId.trim() || undefined,
      startTime,
      endTime,
      page: query.page,
      size: query.size
    })
    if (seq !== loadSeq) return
    records.value = res.records
    total.value = res.total
  } catch {
    if (seq !== loadSeq) return
    records.value = []
    loadError.value = '系统操作日志加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function search() {
  query.page = 1
  fetchLogs()
}

function resetFilters() {
  query.actorUserId = undefined
  query.action = ''
  query.outcome = ''
  query.traceId = ''
  query.timeRange = []
  query.page = 1
  fetchLogs()
}

function openDetail(row: OperationLogItem) {
  technicalPanels.value = []
  activeItem.value = row
  drawerVisible.value = true
}

function formatActor(row: OperationLogItem) {
  return row.actorName?.trim() || (row.actorUserId != null ? `账号 #${row.actorUserId}` : '未记录账号')
}

function showRecorded(value: string | null | undefined, fallback = '未记录') {
  return value?.trim() ? value : fallback
}

async function copyTraceId(traceId: string) {
  try {
    if (!navigator.clipboard) {
      ElMessage.warning('当前浏览器环境不支持自动复制，请手动复制')
      return
    }
    await navigator.clipboard.writeText(traceId)
    ElMessage.success('已复制请求追踪编号')
  } catch {
    ElMessage.warning('复制失败，请手动复制')
  }
}

onMounted(fetchLogs)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <div class="header-title">
          <span>系统操作日志</span>
          <el-tooltip
            content="记录关键业务操作和耗时，日志摘要隐藏敏感参数。操作时间使用北京时间。"
            placement="top"
          >
            <span class="tech-note">（记录说明）</span>
          </el-tooltip>
        </div>
        <router-link
          v-if="route.query.from === 'performance'"
          :to="{ name: 'performance-dashboard', query: { start: route.query.start, end: route.query.end, threshold: route.query.threshold } }"
        >返回接口性能监控</router-link>
      </div>
    </template>

    <div class="filters">
      <el-tooltip content="排查指定账号的操作时，可填写该账号的系统用户编号。" placement="top">
        <el-input-number v-model="query.actorUserId" :min="1" :precision="0" placeholder="系统用户编号" controls-position="right" />
      </el-tooltip>
      <el-select
        v-model="query.action"
        filterable
        allow-create
        default-first-option
        clearable
        placeholder="操作类型"
        style="width: 210px"
      >
        <el-option
          v-for="opt in AUDIT_ACTION_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-select v-model="query.outcome" placeholder="执行结果" clearable style="width: 150px">
        <el-option
          v-for="opt in AUDIT_OUTCOME_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-input v-model="query.traceId" placeholder="请求追踪编号" clearable style="width: 200px" />
      <el-date-picker
        v-model="query.timeRange"
        type="datetimerange"
        value-format="YYYY-MM-DDTHH:mm:ss"
        range-separator="至"
        start-placeholder="开始时间（北京时间）"
        end-placeholder="结束时间（北京时间）"
      />
      <el-button type="primary" :loading="loading" @click="search">查询</el-button>
      <el-button @click="resetFilters">重置</el-button>
    </div>

    <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="fetchLogs">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="!loading && records.length === 0" description="当前筛选条件下暂无已记录的操作" />
    <el-table v-else v-loading="loading" :data="records" class="audit-list" stripe>
      <el-table-column label="操作类型" min-width="140">
        <template #default="{ row }">{{ formatAuditAction(row.action) }}</template>
      </el-table-column>
      <el-table-column label="操作对象" min-width="200">
        <template #default="{ row }">{{ formatAuditTarget(row.targetType, row.targetId, row.targetName) }}</template>
      </el-table-column>
      <el-table-column label="操作人" min-width="120">
        <template #default="{ row }">{{ formatActor(row) }}</template>
      </el-table-column>
      <el-table-column label="执行结果" width="130">
        <template #default="{ row }">
          <el-tag :type="formatAuditOutcome(row.outcome).tagType" size="small">
            {{ formatAuditOutcome(row.outcome).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="响应耗时" width="120">
        <template #default="{ row }">
          <span :class="{ 'slow-ms': row.durationMs >= 500 }">{{ row.durationMs }} 毫秒</span>
        </template>
      </el-table-column>
      <el-table-column label="操作时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.occurredAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openDetail(row)">查看详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        layout="total, prev, pager, next"
        :total="total"
        @current-change="fetchLogs"
      />
    </div>

    <el-drawer v-model="drawerVisible" title="操作日志详情" size="min(100%, 640px)">
      <template v-if="activeItem">
        <el-descriptions class="detail-table" title="业务信息" :column="1" border>
          <el-descriptions-item label="操作类型">
            {{ formatAuditAction(activeItem.action) }}
          </el-descriptions-item>
          <el-descriptions-item label="操作对象">
            {{ formatAuditTarget(activeItem.targetType, activeItem.targetId, activeItem.targetName) }}
          </el-descriptions-item>
          <el-descriptions-item label="操作人">
            {{ formatActor(activeItem) }}
          </el-descriptions-item>
          <el-descriptions-item label="执行结果">
            <el-tag :type="formatAuditOutcome(activeItem.outcome).tagType" size="small">
              {{ formatAuditOutcome(activeItem.outcome).label }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="响应耗时">
            <span :class="{ 'slow-ms': activeItem.durationMs >= 500 }">
              {{ activeItem.durationMs }} 毫秒
            </span>
            <el-tag v-if="activeItem.durationMs >= 500" type="danger" size="small" style="margin-left: 8px">
              慢请求
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="操作时间">
            {{ formatShanghaiTime(activeItem.occurredAt) }}
          </el-descriptions-item>
        </el-descriptions>

        <el-collapse v-model="technicalPanels" class="technical-details">
          <el-collapse-item title="技术与排障信息" name="technical">
            <el-descriptions class="detail-table" :column="1" border>
              <el-descriptions-item label="请求追踪编号">
                <div class="trace-row">
                  <span>{{ showRecorded(activeItem.traceId) }}</span>
                  <el-button
                    v-if="activeItem.traceId?.trim()"
                    type="primary"
                    link
                    size="small"
                    aria-label="复制请求追踪编号"
                    @click="copyTraceId(activeItem.traceId)"
                  >复制</el-button>
                </div>
              </el-descriptions-item>
              <el-descriptions-item label="原始动作编码">{{ showRecorded(activeItem.action) }}</el-descriptions-item>
              <el-descriptions-item label="原始对象类型">{{ showRecorded(activeItem.targetType) }}</el-descriptions-item>
              <el-descriptions-item label="原始对象编号">{{ showRecorded(activeItem.targetId) }}</el-descriptions-item>
              <el-descriptions-item label="异常类型">{{ showRecorded(activeItem.errorType, '无异常类型记录') }}</el-descriptions-item>
              <el-descriptions-item label="脱敏参数摘要">
                <div class="audit-summary">{{ showRecorded(activeItem.summary, '无参数摘要') }}</div>
              </el-descriptions-item>
            </el-descriptions>
          </el-collapse-item>
        </el-collapse>
      </template>
    </el-drawer>
  </el-card>
</template>

<style scoped>
.header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.tech-note {
  font-size: 12px;
  color: #909399;
  cursor: help;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.slow-ms {
  color: #f56c6c;
  font-weight: 700;
}
.audit-list :deep(.cell),
.detail-table :deep(.el-descriptions__cell) {
  overflow-wrap: anywhere;
  word-break: normal;
}
.detail-table :deep(.el-descriptions__table) {
  table-layout: fixed;
  width: 100%;
}
.detail-table :deep(.el-descriptions__label) {
  width: clamp(92px, 25vw, 130px);
  vertical-align: top;
}
.technical-details {
  margin-top: 20px;
}
.trace-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.trace-row span {
  min-width: 0;
  user-select: text;
}
.trace-row :deep(.el-button) {
  flex-shrink: 0;
}
.audit-summary {
  white-space: pre-wrap;
}
.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
