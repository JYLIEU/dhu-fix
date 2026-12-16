<script setup lang="ts">
import { onMounted, reactive, ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listOrders, type OrderView } from '@/api/orders'
import { listActiveSkillCategories, type DictionaryItem } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import { formatTime, priorityText, statusTag, statusText } from '@/utils/m2Formatters'
import { optionQueryValue, positiveQueryInteger } from '@/utils/m4Navigation'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const currentUserId = computed(() => authStore.currentUser?.userId ?? 0)
const loading = ref(false)
const orders = ref<OrderView[]>([])
const total = ref(0)

const STATUS_FILTER_OPTIONS = [
  { label: '待审核', value: 'PENDING_REVIEW' },
  { label: '待补充资料', value: 'NEED_INFO' },
  { label: '待派单', value: 'TO_ASSIGN' },
  { label: '待接单', value: 'ASSIGNED' },
  { label: '维修中', value: 'PROCESSING' },
  { label: '待验收', value: 'TO_ACCEPT' },
  { label: '待返修', value: 'REWORK' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已撤销', value: 'CANCELLED' },
  { label: '已驳回', value: 'REJECTED' }
]
const PRIORITY_FILTER_OPTIONS = [
  { label: '低', value: 'LOW' },
  { label: '普通', value: 'NORMAL' },
  { label: '紧急', value: 'HIGH' },
  { label: '特急', value: 'URGENT' }
]

const page = ref(positiveQueryInteger(route.query.page) ?? 1)
const size = ref(positiveQueryInteger(route.query.size) ?? 10)

// 故障类别来自 M1 字典（仅启用项），用于按类别名称筛选与展示。
const categoryOptions = ref<DictionaryItem[]>([])
const categoryName = computed(() => {
  const names = new Map(categoryOptions.value.map((item) => [item.id, item.name]))
  return (id: number) => names.get(id) ?? `类别#${id}`
})
const filters = reactive({
  status: optionQueryValue(route.query.status, STATUS_FILTER_OPTIONS),
  priority: optionQueryValue(route.query.priority, PRIORITY_FILTER_OPTIONS),
  categoryId: positiveQueryInteger(route.query.categoryId),
  keyword: typeof route.query.keyword === 'string' ? route.query.keyword : ''
})

function currentQuery() {
  return {
    status: filters.status || undefined,
    priority: filters.priority || undefined,
    categoryId: filters.categoryId,
    keyword: filters.keyword || undefined,
    page: page.value,
    size: size.value
  }
}

function syncQuery() {
  router.replace({ query: currentQuery() })
}

async function load() {
  loading.value = true
  try {
    const result = await listOrders({
      status: filters.status || undefined,
      priority: filters.priority || undefined,
      categoryId: filters.categoryId,
      keyword: filters.keyword || undefined,
      page: page.value,
      size: size.value
    })
    orders.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  syncQuery()
  load()
}

function reset() {
  filters.status = ''
  filters.priority = ''
  filters.categoryId = undefined
  filters.keyword = ''
  search()
}

function onPageChange() {
  syncQuery()
  load()
}

function openDetail(row: OrderView) {
  router.push({ name: 'm2-order-detail', params: { orderId: row.id }, query: currentQuery() })
}

function openQualityWorkbench(row: OrderView) {
  router.push({
    path: '/quality/workbench',
    query: {
      orderId: String(row.id),
      source: 'm2-order-list',
      returnTo: router.resolve({ path: '/m2/orders', query: currentQuery() }).fullPath,
      repairRound: String(row.repairRound)
    }
  })
}

async function loadCategories() {
  try {
    const result = await listActiveSkillCategories(1)
    categoryOptions.value = result.records
  } catch { /* 公共HTTP提示，筛选能力降级为编号兜底。 */ }
}

onMounted(() => {
  load()
  loadCategories()
})
</script>

<template>
  <el-card shadow="never">
    <div class="toolbar">
      <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 150px">
        <el-option v-for="option in STATUS_FILTER_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="filters.priority" placeholder="全部优先级" clearable style="width: 130px">
        <el-option v-for="option in PRIORITY_FILTER_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="filters.categoryId" filterable clearable placeholder="全部类别" style="width: 150px">
        <el-option v-for="item in categoryOptions" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-input v-model="filters.keyword" placeholder="工单号 / 标题" clearable style="width: 200px" @keyup.enter="search" />
      <el-button type="primary" @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <el-button type="primary" plain @click="router.push('/m2/orders/create')">新建报修</el-button>
    </div>

    <el-table v-loading="loading" :data="orders" border @row-dblclick="openDetail">
      <el-table-column prop="orderNo" label="工单号" min-width="190" />
      <el-table-column prop="title" label="故障标题" min-width="180" show-overflow-tooltip />
      <el-table-column label="故障类别" width="110">
        <template #default="{ row }">{{ categoryName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column label="优先级" width="90">
        <template #default="{ row }">{{ priorityText(row.priority) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="repairRound" label="轮次" width="70" />
      <el-table-column label="维修人员" width="120">
        <template #default="{ row }">{{ row.worker?.displayName ?? (row.workerId ? `维修员 #${row.workerId}` : '-') }}</template>
      </el-table-column>
      <el-table-column label="SLA 截止" min-width="165">
        <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
      </el-table-column>
      <el-table-column label="创建时间" min-width="165">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="190" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" plain @click="openDetail(row)">详情</el-button>
          <el-button
            v-if="row.status === 'TO_ACCEPT' && row.reporterId === currentUserId"
            size="small"
            type="success"
            plain
            @click="openQualityWorkbench(row)"
          >验收</el-button>
          <el-button
            v-else-if="row.status === 'COMPLETED' && row.reporterId === currentUserId"
            size="small"
            type="success"
            plain
            @click="openQualityWorkbench(row)"
          >评价</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="page"
      v-model:page-size="size"
      class="pager"
      layout="total, prev, pager, next"
      :total="total"
      @current-change="onPageChange"
    />
  </el-card>
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
