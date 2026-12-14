<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getOrder, listOrders, type OrderView } from '@/api/orders'
import { useAuthStore } from '@/stores/auth'
import { formatOrderStatus, formatShanghaiTime, isAdmin } from '@/utils/m4Formatters'
import { m2QualitySource, optionQueryValue, positiveQueryInteger, qualityReturnPath } from '@/utils/m4Navigation'
import QualityActionPanel from './QualityActionPanel.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const currentUserId = computed(() => authStore.currentUser?.userId ?? 0)
const currentUserRoles = computed(() => authStore.currentUser?.roles ?? [])
const isAuthenticated = computed(() => authStore.isAuthenticated)
const workerOnly = computed(() => !isAdmin(currentUserRoles.value) && currentUserRoles.value.includes('WORKER'))
const orderListPath = computed(() => workerOnly.value ? '/maintenance/tasks' : '/m2/orders')
const orderListLabel = computed(() => workerOnly.value ? '返回维修任务' : '返回工单列表')
const sourcePath = computed(() => qualityReturnPath(router, route.query, currentUserRoles.value))
const sourceRoute = computed(() => sourcePath.value ? router.resolve(sourcePath.value) : undefined)
const sourceLabel = computed(() => {
  const name = sourceRoute.value?.name
  if (name === 'notification-center') return '返回消息中心'
  if (name === 'sla-events') return '返回超时预警'
  if (name === 'repair-workspace') return '返回维修工作台'
  if (name === 'maintenance-tasks') return '返回维修任务'
  if (name === 'm2-order-detail') return '返回原工单详情'
  return name ? '返回工单列表' : ''
})
const relatedRound = computed(() => positiveQueryInteger(route.query.repairRound))
const repairWorkspaceLink = computed(() => {
  const selected = order.value
  if (sourceRoute.value?.name === 'repair-workspace' || !workerOnly.value || !selected?.workerId || selected.reporterId === currentUserId.value
    || !['ASSIGNED', 'PROCESSING'].includes(selected.status)) return undefined
  return {
    name: 'repair-workspace',
    params: { orderId: selected.id },
    query: { returnTo: route.fullPath }
  }
})

const STATUS_FILTER_OPTIONS = [
  { label: '待验收', value: 'TO_ACCEPT' },
  { label: '全部工单', value: '' },
  { label: '待返修协调', value: 'REWORK' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '维修中', value: 'PROCESSING' }
]
const PAGE_SIZES = [10, 20, 50]

const inputOrderId = ref<number | undefined>(undefined)
const order = ref<OrderView | null>(null)
const myOrders = ref<OrderView[]>([])
const statusFilter = ref(route.query.status === '' ? '' : optionQueryValue(route.query.status, STATUS_FILTER_OPTIONS) || 'TO_ACCEPT')
const keywordFilter = ref(typeof route.query.keyword === 'string' ? route.query.keyword : '')
const page = ref(positiveQueryInteger(route.query.page) ?? 1)
const routeSize = positiveQueryInteger(route.query.size) ?? 20
const size = ref(PAGE_SIZES.includes(routeSize) ? routeSize : 20)
const total = ref(0)
const loadingOrder = ref(false)
const loadingList = ref(false)
const loadError = ref<string | null>(null)
const listError = ref<string | null>(null)
let loadSeq = 0
let listLoadSeq = 0

const routeOrderError = computed(() => {
  const raw = route.query.orderId
  if (raw === undefined || raw === null || raw === '') return null
  return positiveQueryInteger(raw)
    ? null
    : '工单编号格式无效，请从工单列表或消息提醒选择有效工单'
})

function parsePositiveOrderId(raw: unknown): number | null {
  if (raw === undefined || raw === null || raw === '') return null
  return positiveQueryInteger(raw) ?? -1
}

async function fetchOrderList() {
  if (!isAuthenticated.value) {
    listLoadSeq++
    myOrders.value = []
    total.value = 0
    listError.value = null
    return
  }
  const seq = ++listLoadSeq
  loadingList.value = true
  listError.value = null
  try {
    const res = await listOrders({
      status: statusFilter.value || undefined,
      keyword: keywordFilter.value.trim() || undefined,
      page: page.value,
      size: size.value
    })
    if (seq !== listLoadSeq) return
    myOrders.value = res.records
    total.value = res.total
  } catch {
    if (seq !== listLoadSeq) return
    myOrders.value = []
    total.value = 0
    listError.value = '工单列表加载失败，请重试'
  } finally {
    if (seq === listLoadSeq) {
      loadingList.value = false
    }
  }
}

function handleFilterChange() {
  page.value = 1
  fetchOrderList()
}

function resetListFilters() {
  statusFilter.value = 'TO_ACCEPT'
  keywordFilter.value = ''
  page.value = 1
  fetchOrderList()
}

async function loadOrder(targetId: number) {
  if (!isAuthenticated.value) {
    order.value = null
    loadError.value = '请先登录后再加载真实工单'
    return
  }
  const seq = ++loadSeq
  loadingOrder.value = true
  order.value = null
  loadError.value = null
  try {
    const detail = await getOrder(targetId)
    if (seq !== loadSeq) return
    order.value = detail
    inputOrderId.value = detail.id
  } catch (err: unknown) {
    if (seq !== loadSeq) return
    order.value = null
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 403) {
      loadError.value = '您无权查看该工单的质量与验收信息'
    } else if (status === 404) {
      loadError.value = '工单不存在或您无权访问该工单'
    } else if (status === 401) {
      loadError.value = '登录状态已失效，请重新登录'
    } else {
      loadError.value = '加载工单详情失败，请稍后重试'
    }
  } finally {
    if (seq === loadSeq) {
      loadingOrder.value = false
    }
  }
}

function handleManualSearch() {
  if (!inputOrderId.value || !Number.isInteger(inputOrderId.value) || inputOrderId.value <= 0) {
    loadError.value = '请输入有效的正整数工单编号'
    order.value = null
    return
  }
  handleSelectOrder(inputOrderId.value)
}

function handleSelectOrder(selectedId: number) {
  if (!selectedId) return
  if (selectedId === positiveQueryInteger(route.query.orderId)) return
  router.replace({ name: 'quality-workbench', query: workbenchQuery(selectedId) })
}

function workbenchQuery(orderId: number, repairRound?: number) {
  const source = m2QualitySource(sourceRoute.value?.name)
  const returnTo = qualityReturnPath(router, { orderId: String(orderId), source, returnTo: sourcePath.value }, currentUserRoles.value)
  return {
    orderId,
    repairRound,
    source: returnTo ? source : undefined,
    returnTo,
    status: statusFilter.value,
    keyword: keywordFilter.value.trim() || undefined,
    page: page.value,
    size: size.value
  }
}

function openOrderDetail(current: OrderView) {
  if (sourcePath.value && sourceRoute.value?.name === 'm2-order-detail') {
    return router.push(sourcePath.value)
  }
  return router.push({
    name: 'm2-order-detail',
    params: { orderId: current.id },
    query: {
      repairRound: relatedRound.value ?? current.repairRound,
      returnTo: router.resolve({ name: 'quality-workbench', query: workbenchQuery(current.id, relatedRound.value) }).fullPath
    }
  })
}

function handleOrderMutated(targetOrderId: number) {
  loadOrder(targetOrderId)
  fetchOrderList()
}

function reloadCurrent() {
  const parsed = parsePositiveOrderId(route.query.orderId)
  if (parsed && parsed > 0) {
    loadOrder(parsed)
  } else if (order.value) {
    loadOrder(order.value.id)
  }
}

function syncFromRoute() {
  const parsed = parsePositiveOrderId(route.query.orderId)
  if (parsed === null) {
    loadSeq++
    order.value = null
    loadError.value = null
    inputOrderId.value = undefined
    return
  }
  if (parsed < 0) {
    loadSeq++
    order.value = null
    inputOrderId.value = undefined
    loadError.value = '工单编号格式无效，请从工单列表或消息提醒选择有效工单'
    return
  }
  inputOrderId.value = parsed
  loadOrder(parsed)
}

watch(() => route.query.orderId, syncFromRoute)
watch(
  () => [authStore.isAuthenticated, authStore.sessionVersion],
  ([authed]) => {
    if (authed) {
      page.value = 1
      fetchOrderList()
      syncFromRoute()
    } else {
      loadSeq++
      listLoadSeq++
      order.value = null
      myOrders.value = []
      total.value = 0
      loadError.value = null
      listError.value = null
    }
  }
)

onMounted(() => {
  fetchOrderList()
  syncFromRoute()
})
</script>

<template>
  <div class="quality-workbench">
    <el-card shadow="never" style="margin-bottom: 16px">
      <template #header>
        <div class="workbench-header">
          <span>验收与评价工作台</span>
          <div class="workbench-links">
            <router-link v-if="repairWorkspaceLink" :to="repairWorkspaceLink">打开维修工作台</router-link>
            <router-link v-if="sourcePath" :to="sourcePath">{{ sourceLabel }}</router-link>
            <router-link v-else-if="isAuthenticated" :to="orderListPath">{{ orderListLabel }}</router-link>
          </div>
        </div>
      </template>

      <el-alert
        v-if="!isAuthenticated"
        type="warning"
        show-icon
        :closable="false"
        title="当前未登录"
        description="请先使用真实账号登录系统后，再选择工单进行验收、返修或评价操作。"
        style="margin-bottom: 12px"
      >
        <template #default>
          <el-button type="primary" size="small" @click="router.push('/login')">前往登录</el-button>
        </template>
      </el-alert>

      <template v-else>
        <div class="list-toolbar">
          <div class="list-title">{{ isAdmin(currentUserRoles) ? '管辖范围内的工单' : '与我相关的工单' }}</div>
          <div class="list-filters">
            <el-radio-group v-model="statusFilter" size="small" @change="handleFilterChange">
              <el-radio-button
                v-for="opt in STATUS_FILTER_OPTIONS"
                :key="opt.value"
                :value="opt.value"
              >
                {{ opt.label }}
              </el-radio-button>
            </el-radio-group>
            <el-input
              v-model="keywordFilter"
              placeholder="按标题或工单号筛选"
              clearable
              style="width: 210px"
              @keyup.enter="handleFilterChange"
              @clear="handleFilterChange"
            />
            <el-button type="primary" plain :loading="loadingList" @click="handleFilterChange">查询</el-button>
            <el-button @click="resetListFilters">重置</el-button>
          </div>
        </div>

        <el-alert
          v-if="listError"
          type="error"
          show-icon
          :closable="false"
          :title="listError"
          style="margin-bottom: 12px"
        >
          <template #default>
            <el-button type="primary" link @click="fetchOrderList">重试</el-button>
          </template>
        </el-alert>

        <el-table
          v-loading="loadingList"
          :data="myOrders"
          size="small"
          stripe
          style="margin-bottom: 12px"
          empty-text="当前筛选条件下暂无相关工单"
        >
          <el-table-column prop="orderNo" label="工单号" width="160" />
          <el-table-column prop="title" label="报修标题" min-width="180" show-overflow-tooltip />
          <el-table-column label="状态" width="120">
            <template #default="{ row }">
              <el-tag :type="formatOrderStatus(row.status).tagType" size="small">
                {{ formatOrderStatus(row.status).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="轮次" width="80">
            <template #default="{ row }">第 {{ row.repairRound }} 轮</template>
          </el-table-column>
          <el-table-column label="创建时间" width="170">
            <template #default="{ row }">{{ formatShanghaiTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <el-button
                :type="order?.id === row.id ? 'success' : 'primary'"
                link
                @click="handleSelectOrder(row.id)"
              >
                {{ order?.id === row.id ? '当前工单' : '查看工单' }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="list-pager">
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="size"
            :page-sizes="PAGE_SIZES"
            layout="total, sizes, prev, pager, next"
            :total="total"
            @current-change="fetchOrderList"
            @size-change="handleFilterChange"
          />
        </div>

        <el-divider style="margin: 12px 0" />

        <el-form inline class="toolbar-form">
          <el-form-item label="按系统编号定位">
            <el-input-number v-model="inputOrderId" :min="1" :precision="0" controls-position="right" placeholder="系统工单编号" />
          </el-form-item>

          <el-form-item>
            <el-button type="primary" :loading="loadingOrder" @click="handleManualSearch">加载工单</el-button>
            <el-button v-if="order" @click="openOrderDetail(order)">查看业务详情</el-button>
          </el-form-item>
        </el-form>
      </template>

      <div v-if="order" class="order-brief">
        <span>工单号：{{ order.orderNo }}</span>
        <span>标题：{{ order.title }}</span>
        <span v-if="relatedRound">关联记录：第 {{ relatedRound }} 轮维修</span>
        <span v-if="order.reporterId === currentUserId">由我提交</span>
      </div>
    </el-card>

    <el-skeleton v-if="loadingOrder" :rows="4" animated />

    <el-alert
      v-else-if="routeOrderError || loadError"
      type="error"
      show-icon
      :closable="false"
      :title="routeOrderError || loadError || ''"
      style="margin-bottom: 16px"
    >
      <template #default>
        <el-button type="primary" link @click="reloadCurrent">重新加载</el-button>
        <el-button type="info" link @click="router.push(sourcePath || orderListPath)">{{ sourceLabel || orderListLabel }}</el-button>
      </template>
    </el-alert>

    <el-empty
      v-else-if="!order"
      description="请从上方列表选择工单或输入工单编号查看维修记录、验收历史与服务评价"
    />

    <QualityActionPanel
      v-else
      :order-id="order.id"
      :status="order.status"
      :version="order.version"
      :repair-round="order.repairRound"
      :reporter-id="order.reporterId"
      :worker-assigned="order.workerId != null"
      :current-user-id="currentUserId"
      :current-user-roles="currentUserRoles"
      @state-changed="handleOrderMutated(order.id)"
      @conflict-refresh="handleOrderMutated(order.id)"
    />
  </div>
</template>

<style scoped>
.workbench-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.workbench-links a {
  color: var(--el-color-primary);
  font-size: 13px;
  text-decoration: none;
}
.list-toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}
.list-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}
.list-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.list-pager {
  display: flex;
  justify-content: flex-end;
}
.toolbar-form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}
.order-brief {
  display: flex;
  flex-wrap: wrap;
  gap: 20px;
  font-size: 13px;
  color: #606266;
}
</style>
