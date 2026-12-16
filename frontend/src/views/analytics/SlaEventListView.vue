<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listSlaEvents, type SlaEventItem } from '@/api/sla'
import {
  formatShanghaiTime,
  formatSlaEventStatus,
  formatSlaEventType,
  SLA_EVENT_STATUS_OPTIONS,
  SLA_EVENT_TYPE_OPTIONS
} from '@/utils/m4Formatters'
import { businessReturnPath, optionQueryValue, positiveQueryInteger } from '@/utils/m4Navigation'
import { useAuthStore } from '@/stores/auth'
import CampusScopeSelect from './CampusScopeSelect.vue'
import LocalSlaAcceptancePanel from './LocalSlaAcceptancePanel.vue'
import { useSlaEventFilters } from './useSlaEventFilters'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const loading = ref(false)
const loadError = ref<string | null>(null)
const localAcceptanceEnabled = ref(false)
const schedulingEnabled = ref<boolean | null>(null)
const total = ref(0)
const records = ref<SlaEventItem[]>([])
const drawerVisible = ref(false)
const activeEvent = ref<SlaEventItem | null>(null)
const selectedEventId = ref(positiveQueryInteger(route.query.selectedEventId))
const notificationOrigin = computed(() => businessReturnPath(router, route.query.returnTo, auth.currentUser?.roles ?? [],
  ['notification-center'], 'sla-events'))
let loadSeq = 0
let pendingEventKey: string | undefined

const routeFilters = () => ({
  orderId: positiveQueryInteger(route.query.orderId),
  keyword: typeof route.query.keyword === 'string' ? route.query.keyword.slice(0, 255) : '',
  campusId: positiveQueryInteger(route.query.campusId),
  eventType: optionQueryValue(route.query.eventType, SLA_EVENT_TYPE_OPTIONS),
  status: optionQueryValue(route.query.status, SLA_EVENT_STATUS_OPTIONS)
})
const { filters, query, sourceCampusUnavailable, markUnavailableCampus, applyFilters, clearCampusScope } = useSlaEventFilters(
  routeFilters(), positiveQueryInteger(route.query.page) ?? 1
)

async function fetchEvents() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const res = await listSlaEvents({
      orderId: query.orderId,
      keyword: query.keyword.trim() || undefined,
      campusId: query.campusId,
      eventType: query.eventType || undefined,
      status: query.status || undefined,
      page: query.page,
      size: query.size
    })
    if (seq !== loadSeq) return
    records.value = res.records
    total.value = res.total
    schedulingEnabled.value = res.schedulingEnabled ?? null
    localAcceptanceEnabled.value = res.localAcceptanceEnabled === true
    if (pendingEventKey) {
      const event = res.records.find((row) => row.eventKey === pendingEventKey)
      pendingEventKey = undefined
      if (event) openDetail(event)
    }
  } catch {
    if (seq !== loadSeq) return
    records.value = []
    total.value = 0
    schedulingEnabled.value = null
    localAcceptanceEnabled.value = false
    loadError.value = '超时处置记录加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function search() {
  applyFilters()
  fetchEvents()
}

function searchWithoutSourceCampus() {
  clearCampusScope()
  fetchEvents()
}

function clearOrderScope() {
  filters.orderId = undefined
  search()
}

function goToPage(page: number) {
  if (query.page === page) return
  query.page = page
  fetchEvents()
}

function openDetail(row: SlaEventItem) {
  selectedEventId.value = row.id
  activeEvent.value = row
  drawerVisible.value = true
}

function goToOrder(event: SlaEventItem) {
  const returnTo = router.resolve({
    name: 'sla-events',
    query: {
      ...query,
      selectedEventId: event.id,
      returnTo: notificationOrigin.value,
      keyword: query.keyword.trim() || undefined,
      eventType: query.eventType || undefined,
      status: query.status || undefined
    }
  }).fullPath
  router.push({
    name: 'm2-order-detail', params: { orderId: event.orderId }, query: { repairRound: event.repairRound, returnTo }
  })
}

function loadFromRoute() {
  pendingEventKey = notificationOrigin.value && typeof route.query.eventKey === 'string' ? route.query.eventKey : undefined
  fetchEvents()
}

watch(() => route.query, () => {
  if (route.name !== 'sla-events') return
  drawerVisible.value = false
  activeEvent.value = null
  selectedEventId.value = positiveQueryInteger(route.query.selectedEventId)
  clearCampusScope()
  const next = routeFilters()
  Object.assign(filters, next)
  Object.assign(query, next, { page: positiveQueryInteger(route.query.page) ?? 1 })
  loadFromRoute()
})
onMounted(loadFromRoute)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <span>超时预警与处置</span>
        <el-button v-if="notificationOrigin" link type="primary" @click="router.push(notificationOrigin)">返回消息中心</el-button>
        <el-tag v-if="schedulingEnabled !== null" :type="schedulingEnabled ? 'success' : 'warning'" effect="plain">
          {{ schedulingEnabled ? '自动超时处置已启用' : '自动超时处置已关闭' }}
        </el-tag>
      </div>
    </template>

    <LocalSlaAcceptancePanel v-if="localAcceptanceEnabled" @processed="fetchEvents" />

    <div class="filters">
      <el-input
        v-model="filters.keyword"
        class="keyword-filter"
        placeholder="搜索工单编号或标题"
        aria-label="搜索工单编号或标题"
        :maxlength="255"
        clearable
        @keyup.enter="search"
      />
      <el-tag v-if="filters.orderId" closable @close="clearOrderScope">已定位来源工单</el-tag>
      <CampusScopeSelect v-model="filters.campusId" @unavailable="markUnavailableCampus" />
      <el-tag v-if="sourceCampusUnavailable && !loadError" closable @close="searchWithoutSourceCampus">来源校区不可用</el-tag>
      <el-select v-model="filters.eventType" placeholder="全部超时类型" clearable style="width: 170px">
        <el-option
          v-for="opt in SLA_EVENT_TYPE_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-select v-model="filters.status" placeholder="全部处置状态" clearable style="width: 170px">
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
        <el-button v-if="sourceCampusUnavailable" type="primary" link @click="searchWithoutSourceCampus">
          清除来源校区并查询
        </el-button>
      </template>
    </el-alert>
    <el-empty
      v-else-if="!loading && records.length === 0"
      :description="query.keyword.trim() || query.orderId || query.campusId || query.eventType || query.status
        ? '暂无符合筛选条件的超时预警记录' : '暂无超时预警记录'"
    />
    <el-table v-else v-loading="loading" :data="records" row-key="id" highlight-current-row
      :current-row-key="selectedEventId" stripe>
      <el-table-column label="工单编号" min-width="165">
        <template #default="{ row }">{{ row.orderNo || '编号不可用' }}</template>
      </el-table-column>
      <el-table-column label="工单标题" min-width="200">
        <template #default="{ row }">{{ row.orderTitle || '标题不可用' }}</template>
      </el-table-column>
      <el-table-column label="维修轮次" width="90">
        <template #default="{ row }">第 {{ row.repairRound }} 轮</template>
      </el-table-column>
      <el-table-column label="超时类型" width="130">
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

    <div v-if="!loadError && total > 0" class="pager">
      <el-pagination
        :current-page="query.page"
        :page-size="query.size"
        layout="total, prev, pager, next"
        :total="total"
        @update:current-page="goToPage"
      />
    </div>

    <el-drawer v-model="drawerVisible" title="超时预警详情" size="min(460px, 95vw)">
      <template v-if="activeEvent">
        <el-descriptions title="业务信息" :column="1" border>
          <el-descriptions-item label="工单编号">{{ activeEvent.orderNo || '编号不可用' }}</el-descriptions-item>
          <el-descriptions-item label="工单标题">{{ activeEvent.orderTitle || '标题不可用' }}</el-descriptions-item>
          <el-descriptions-item label="维修轮次">第 {{ activeEvent.repairRound }} 轮</el-descriptions-item>
          <el-descriptions-item label="超时类型">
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
  gap: 8px;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.keyword-filter {
  width: min(100%, 260px);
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
