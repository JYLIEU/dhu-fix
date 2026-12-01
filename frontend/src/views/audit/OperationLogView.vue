<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listOperationLogs, type OperationLogItem } from '@/api/audit'
import { formatShanghaiTime } from '@/utils/m4Formatters'

const loading = ref(false)
const total = ref(0)
const records = ref<OperationLogItem[]>([])
const drawerVisible = ref(false)
const activeItem = ref<OperationLogItem | null>(null)

const query = reactive({
  actorUserId: undefined as number | undefined,
  action: '',
  outcome: '',
  traceId: '',
  timeRange: [] as string[],
  page: 1,
  size: 20
})

const OUTCOME_TAG: Record<string, 'success' | 'danger' | 'warning'> = {
  SUCCESS: 'success',
  ROLLED_BACK: 'warning',
  FAILED: 'danger'
}

async function fetchLogs() {
  loading.value = true
  try {
    const startTime = query.timeRange?.[0] ? new Date(query.timeRange[0]).toISOString() : undefined
    const endTime = query.timeRange?.[1] ? new Date(query.timeRange[1]).toISOString() : undefined
    const res = await listOperationLogs({
      actorUserId: query.actorUserId,
      action: query.action || undefined,
      outcome: query.outcome || undefined,
      traceId: query.traceId || undefined,
      startTime,
      endTime,
      page: query.page,
      size: query.size
    })
    records.value = res.records
    total.value = res.total
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  fetchLogs()
}

function openDetail(row: OperationLogItem) {
  activeItem.value = row
  drawerVisible.value = true
}

async function copyTraceId(traceId: string) {
  await navigator.clipboard?.writeText(traceId).catch(() => undefined)
  ElMessage.success(`已复制 traceId：${traceId}`)
}

onMounted(fetchLogs)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <span>Spring AOP 操作审计与性能监控日志（仅 SYS_ADMIN 可见）</span>
        <el-tag type="warning" effect="plain">Append-Only · 脱敏白名单优先</el-tag>
      </div>
    </template>

    <div class="filters">
      <el-input-number v-model="query.actorUserId" :min="1" placeholder="操作人ID" controls-position="right" />
      <el-input v-model="query.action" placeholder="操作动作 (如 ORDER_INSPECTION)" clearable style="width: 220px" />
      <el-select v-model="query.outcome" placeholder="执行结果" clearable style="width: 150px">
        <el-option label="SUCCESS" value="SUCCESS" />
        <el-option label="ROLLED_BACK" value="ROLLED_BACK" />
        <el-option label="FAILED" value="FAILED" />
      </el-select>
      <el-input v-model="query.traceId" placeholder="追踪号 traceId" clearable style="width: 200px" />
      <el-date-picker
        v-model="query.timeRange"
        type="datetimerange"
        value-format="YYYY-MM-DDTHH:mm:ss"
        range-separator="至"
        start-placeholder="开始时间"
        end-placeholder="结束时间"
      />
      <el-button type="primary" :loading="loading" @click="search">检索</el-button>
    </div>

    <el-empty v-if="!loading && records.length === 0" description="暂无审计日志" />
    <el-table v-else v-loading="loading" :data="records" stripe>
      <el-table-column prop="action" label="动作" width="160" />
      <el-table-column label="目标资源" width="160">
        <template #default="{ row }">{{ row.targetType }} #{{ row.targetId ?? '--' }}</template>
      </el-table-column>
      <el-table-column prop="actorUserId" label="操作人ID" width="100" />
      <el-table-column label="事务结果" width="130">
        <template #default="{ row }">
          <el-tag :type="OUTCOME_TAG[row.outcome] ?? 'danger'" size="small">{{ row.outcome }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="耗时(ms)" width="100">
        <template #default="{ row }">
          <span :class="{ 'slow-ms': row.durationMs >= 500 }">{{ row.durationMs }}</span>
        </template>
      </el-table-column>
      <el-table-column label="traceId" width="180">
        <template #default="{ row }">
          <el-button type="primary" link size="small" @click="copyTraceId(row.traceId)">
            {{ row.traceId }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column label="发生时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.occurredAt) }}</template>
      </el-table-column>
      <el-table-column label="详情" width="90" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openDetail(row)">查看</el-button>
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

    <el-drawer v-model="drawerVisible" title="脱敏审计日志详情" size="420px">
      <el-descriptions v-if="activeItem" :column="1" border>
        <el-descriptions-item label="动作">{{ activeItem.action }}</el-descriptions-item>
        <el-descriptions-item label="结果">{{ activeItem.outcome }}</el-descriptions-item>
        <el-descriptions-item label="耗时">{{ activeItem.durationMs }} ms</el-descriptions-item>
        <el-descriptions-item label="traceId">{{ activeItem.traceId }}</el-descriptions-item>
        <el-descriptions-item label="异常类型">{{ activeItem.errorType ?? '--' }}</el-descriptions-item>
        <el-descriptions-item label="脱敏参数摘要">{{ activeItem.summary ?? '--' }}</el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </el-card>
</template>

<style scoped>
.header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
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
.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
