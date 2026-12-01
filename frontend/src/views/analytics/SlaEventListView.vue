<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listSlaEvents, type SlaEventItem } from '@/api/sla'
import { formatShanghaiTime } from '@/utils/m4Formatters'

const router = useRouter()
const loading = ref(false)
const total = ref(0)
const records = ref<SlaEventItem[]>([])

const query = reactive({
  orderId: undefined as number | undefined,
  campusId: undefined as number | undefined,
  eventType: '',
  status: '',
  page: 1,
  size: 20
})

const STATUS_TAG: Record<string, 'success' | 'warning' | 'danger' | 'info'> = {
  REASSIGNED: 'success',
  NOTIFIED: 'info',
  SKIPPED_CONFLICT: 'info',
  RETRY_WAIT: 'warning',
  ESCALATED: 'danger',
  FAILED: 'danger',
  PENDING: 'warning',
  PROCESSING: 'warning'
}

async function fetchEvents() {
  loading.value = true
  try {
    const res = await listSlaEvents({
      orderId: query.orderId,
      campusId: query.campusId,
      eventType: query.eventType || undefined,
      status: query.status || undefined,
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
  fetchEvents()
}

function goDispatchOrder(orderId: number) {
  // M2 人工调度/工单详情路由联调就位后切换至对应调度页面
  router.push({ path: '/quality/workbench', query: { orderId: String(orderId) } })
}

onMounted(fetchEvents)
</script>

<template>
  <el-card shadow="never">
    <template #header>SLA 超时与提醒事件追踪</template>

    <div class="filters">
      <el-input-number v-model="query.orderId" :min="1" placeholder="工单ID" controls-position="right" />
      <el-input-number v-model="query.campusId" :min="1" placeholder="校区ID(可选)" controls-position="right" />
      <el-select v-model="query.eventType" placeholder="事件类型" clearable style="width: 180px">
        <el-option label="接单超时 ACCEPT_TIMEOUT" value="ACCEPT_TIMEOUT" />
        <el-option label="维修超时 REPAIR_TIMEOUT" value="REPAIR_TIMEOUT" />
        <el-option label="待派单提醒 TO_ASSIGN_REMIND" value="TO_ASSIGN_REMIND" />
        <el-option label="待验收提醒 TO_ACCEPT_REMIND" value="TO_ACCEPT_REMIND" />
      </el-select>
      <el-select v-model="query.status" placeholder="事件状态" clearable style="width: 170px">
        <el-option label="已重派 REASSIGNED" value="REASSIGNED" />
        <el-option label="升级人工 ESCALATED" value="ESCALATED" />
        <el-option label="退避重试 RETRY_WAIT" value="RETRY_WAIT" />
        <el-option label="执行失败 FAILED" value="FAILED" />
        <el-option label="并发跳过 SKIPPED_CONFLICT" value="SKIPPED_CONFLICT" />
        <el-option label="已提醒 NOTIFIED" value="NOTIFIED" />
      </el-select>
      <el-button type="primary" :loading="loading" @click="search">检索</el-button>
    </div>

    <el-empty v-if="!loading && records.length === 0" description="暂无 SLA 超时事件" />
    <el-table v-else v-loading="loading" :data="records" stripe>
      <el-table-column prop="orderId" label="工单ID" width="90" />
      <el-table-column prop="repairRound" label="轮次" width="70" />
      <el-table-column prop="eventType" label="事件类型" width="160" />
      <el-table-column label="状态" width="150">
        <template #default="{ row }">
          <el-tag :type="STATUS_TAG[row.status] ?? 'info'" size="small">{{ row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="retryCount" label="故障重试" width="90" />
      <el-table-column label="截止时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.deadline) }}</template>
      </el-table-column>
      <el-table-column prop="lastError" label="异常摘要" min-width="200" show-overflow-tooltip />
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="goDispatchOrder(row.orderId)">
            {{ row.status === 'ESCALATED' || row.status === 'FAILED' ? '去调度工单' : '查看工单' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        layout="total, prev, pager, next"
        :total="total"
        @current-change="fetchEvents"
      />
    </div>
  </el-card>
</template>

<style scoped>
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
