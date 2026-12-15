<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listSlaEvents, type SlaEventItem } from '@/api/sla'
import {
  formatShanghaiTime,
  formatSlaEventStatus,
  formatSlaEventType,
  SLA_EVENT_STATUS_OPTIONS,
  SLA_EVENT_TYPE_OPTIONS
} from '@/utils/m4Formatters'
import { optionQueryValue, positiveQueryInteger } from '@/utils/m4Navigation'
import CampusScopeSelect from './CampusScopeSelect.vue'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const loadError = ref<string | null>(null)
const total = ref(0)
const records = ref<SlaEventItem[]>([])
const drawerVisible = ref(false)
const activeEvent = ref<SlaEventItem | null>(null)
let loadSeq = 0

const query = reactive({
  orderId: positiveQueryInteger(route.query.orderId),
  campusId: positiveQueryInteger(route.query.campusId),
  eventType: optionQueryValue(route.query.eventType, SLA_EVENT_TYPE_OPTIONS),
  status: optionQueryValue(route.query.status, SLA_EVENT_STATUS_OPTIONS),
  page: positiveQueryInteger(route.query.page) ?? 1,
  size: 20
})

async function fetchEvents() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const res = await listSlaEvents({
      orderId: query.orderId,
      campusId: query.campusId,
      eventType: query.eventType || undefined,
      status: query.status || undefined,
      page: query.page,
      size: query.size
    })
    if (seq !== loadSeq) return
    records.value = res.records
    total.value = res.total
  } catch {
    if (seq !== loadSeq) return
    records.value = []
    loadError.value = '超时预警事件加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function search() {
  query.page = 1
  fetchEvents()
}

function openDetail(row: SlaEventItem) {
  activeEvent.value = row
  drawerVisible.value = true
}

function goToOrder(event: SlaEventItem) {
  const returnTo = router.resolve({
    name: 'sla-events',
    query: { ...query, eventType: query.eventType || undefined, status: query.status || undefined }
  }).fullPath
  router.push({ name: 'quality-workbench', query: { orderId: event.orderId, repairRound: event.repairRound, returnTo } })
}

onMounted(fetchEvents)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <span>超时预警与处置</span>
      </div>
    </template>

    <div class="filters">
      <el-tooltip content="用于精确定位预警，填写工单的系统编号。" placement="top">
        <el-input-number v-model="query.orderId" :min="1" :precision="0" placeholder="系统工单编号" controls-position="right" />
      </el-tooltip>
      <CampusScopeSelect v-model="query.campusId" />
      <el-select v-model="query.eventType" placeholder="全部预警类型" clearable style="width: 170px">
        <el-option
          v-for="opt in SLA_EVENT_TYPE_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-select v-model="query.status" placeholder="全部处置状态" clearable style="width: 170px">
        <el-option
          v-for="opt in SLA_EVENT_STATUS_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-button type="primary" :loading="loading" @click="search">查询</el-button>
    </div>

    <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="fetchEvents">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="!loading && records.length === 0" description="暂无超时预警记录" />
    <el-table v-else v-loading="loading" :data="records" stripe>
      <el-table-column label="工单编号" width="100">
        <template #default="{ row }">#{{ row.orderId }}</template>
      </el-table-column>
      <el-table-column label="维修轮次" width="90">
        <template #default="{ row }">第 {{ row.repairRound }} 轮</template>
      </el-table-column>
      <el-table-column label="预警类型" width="130">
        <template #default="{ row }">
          <el-tag :type="formatSlaEventType(row.eventType).tagType" size="small" effect="plain">
            {{ formatSlaEventType(row.eventType).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="处置状态" width="140">
        <template #default="{ row }">
          <el-tag :type="formatSlaEventStatus(row.status).tagType" size="small">
            {{ formatSlaEventStatus(row.status).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="重试次数" width="100">
        <template #default="{ row }">{{ row.retryCount }} 次</template>
      </el-table-column>
      <el-table-column label="要求截止时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.deadline) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="goToOrder(row)">查看工单</el-button>
          <el-button type="info" link @click="openDetail(row)">详情</el-button>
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

    <el-drawer v-model="drawerVisible" title="超时预警详情" size="460px">
      <template v-if="activeEvent">
        <el-descriptions title="业务信息" :column="1" border>
          <el-descriptions-item label="工单编号">#{{ activeEvent.orderId }}</el-descriptions-item>
          <el-descriptions-item label="维修轮次">第 {{ activeEvent.repairRound }} 轮</el-descriptions-item>
          <el-descriptions-item label="预警类型">
            {{ formatSlaEventType(activeEvent.eventType).label }}
            <div v-if="formatSlaEventType(activeEvent.eventType).description" class="desc-sub">
              {{ formatSlaEventType(activeEvent.eventType).description }}
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="处置状态">
            <el-tag :type="formatSlaEventStatus(activeEvent.status).tagType" size="small">
              {{ formatSlaEventStatus(activeEvent.status).label }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="要求截止时间">
            {{ formatShanghaiTime(activeEvent.deadline) }}
          </el-descriptions-item>
          <el-descriptions-item label="预警发现时间">
            {{ formatShanghaiTime(activeEvent.detectedAt) }}
          </el-descriptions-item>
        </el-descriptions>

        <el-descriptions title="技术与排障信息" :column="1" border style="margin-top: 20px">
          <el-descriptions-item label="SLA 事件键">{{ activeEvent.eventKey }}</el-descriptions-item>
          <el-descriptions-item label="阶段版本">v{{ activeEvent.phaseVersion }}</el-descriptions-item>
          <el-descriptions-item label="重试次数">{{ activeEvent.retryCount }} 次</el-descriptions-item>
          <el-descriptions-item label="下次重试时间">
            {{ formatShanghaiTime(activeEvent.nextRetryAt) }}
          </el-descriptions-item>
          <el-descriptions-item label="异常详情">
            {{ activeEvent.lastError ?? '--' }}
          </el-descriptions-item>
        </el-descriptions>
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
.desc-sub {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
}
</style>
