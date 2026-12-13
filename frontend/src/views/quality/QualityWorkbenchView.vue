<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getOrder, listOrders, type OrderView } from '@/api/orders'
import { useAuthStore } from '@/stores/auth'
import { formatOrderStatus } from '@/utils/m4Formatters'
import QualityActionPanel from './QualityActionPanel.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const currentUserId = computed(() => authStore.currentUser?.userId ?? 0)
const currentUserRoles = computed(() => authStore.currentUser?.roles ?? [])
const isAuthenticated = computed(() => authStore.isAuthenticated)

const inputOrderId = ref<number | undefined>(undefined)
const order = ref<OrderView | null>(null)
const myOrders = ref<OrderView[]>([])
const loadingOrder = ref(false)
const loadingList = ref(false)
const loadError = ref<string | null>(null)
let loadSeq = 0

const routeOrderError = computed(() => {
  const raw = route.query.orderId
  if (raw === undefined || raw === null || raw === '') return null
  const num = Number(raw)
  return Number.isInteger(num) && num > 0
    ? null
    : '工单编号格式无效，请从工单列表或消息提醒选择有效工单'
})

function parsePositiveOrderId(raw: unknown): number | null {
  if (raw === undefined || raw === null || raw === '') return null
  const num = Number(raw)
  return Number.isInteger(num) && num > 0 ? num : -1
}

async function fetchOrderList() {
  if (!isAuthenticated.value) {
    myOrders.value = []
    return
  }
  loadingList.value = true
  try {
    const res = await listOrders({ page: 1, size: 20 })
    myOrders.value = res.records
  } catch {
    myOrders.value = []
  } finally {
    loadingList.value = false
  }
}

async function loadOrder(targetId: number) {
  if (!isAuthenticated.value) {
    order.value = null
    loadError.value = '请先登录后再加载真实工单'
    return
  }
  const seq = ++loadSeq
  loadingOrder.value = true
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
  router.replace({ path: '/quality/workbench', query: { orderId: String(inputOrderId.value) } })
}

function handleSelectOrder(selectedId: number) {
  if (!selectedId) return
  router.replace({ path: '/quality/workbench', query: { orderId: String(selectedId) } })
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
      fetchOrderList()
      syncFromRoute()
    } else {
      loadSeq++
      order.value = null
      myOrders.value = []
      loadError.value = null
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
          <el-tag size="small" type="success" effect="plain">真实工单与身份</el-tag>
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

      <el-form v-else inline class="toolbar-form">
        <el-form-item label="我的相关工单">
          <el-select
            :model-value="order?.id"
            placeholder="从最近工单中选择"
            clearable
            :loading="loadingList"
            style="width: 260px"
            @change="handleSelectOrder"
          >
            <el-option
              v-for="item in myOrders"
              :key="item.id"
              :label="`#${item.id} · ${item.title}（${formatOrderStatus(item.status).label}）`"
              :value="item.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="工单编号">
          <el-input-number v-model="inputOrderId" :min="1" :precision="0" controls-position="right" />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :loading="loadingOrder" @click="handleManualSearch">加载工单</el-button>
          <el-button v-if="order" @click="router.push(`/m2/orders/${order.id}`)">前往工单详情</el-button>
        </el-form-item>
      </el-form>

      <div v-if="order" class="order-brief">
        <span>工单号：{{ order.orderNo }}</span>
        <span>标题：{{ order.title }}</span>
        <span>报修人：#{{ order.reporterId }}</span>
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
        <el-button type="info" link @click="router.push('/m2/orders')">返回工单列表</el-button>
      </template>
    </el-alert>

    <el-empty
      v-else-if="!order"
      description="请选择工单或输入工单编号查看验收历史与服务评价"
    />

    <QualityActionPanel
      v-else
      :order-id="order.id"
      :status="order.status"
      :version="order.version"
      :repair-round="order.repairRound"
      :reporter-id="order.reporterId"
      :current-user-id="currentUserId"
      :current-user-roles="currentUserRoles"
      @state-changed="loadOrder(order.id)"
      @conflict-refresh="loadOrder(order.id)"
    />
  </div>
</template>

<style scoped>
.workbench-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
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
