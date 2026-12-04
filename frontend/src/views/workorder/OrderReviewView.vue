<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listOrders, reviewOrder, type OrderView, type ReviewDecision } from '@/api/orders'
import { formatTime, priorityText, statusTag, statusText } from '@/utils/m2Formatters'

const router = useRouter()
const loading = ref(false)
const orders = ref<OrderView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

async function load() {
  loading.value = true
  try {
    const result = await listOrders({ status: 'PENDING_REVIEW', page: page.value, size: size.value })
    orders.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

async function review(row: OrderView, decision: ReviewDecision) {
  let reason: string | undefined
  if (decision !== 'APPROVE') {
    const { value } = await ElMessageBox.prompt(
      decision === 'REJECT' ? '请填写驳回原因' : '请说明需要补充的资料',
      decision === 'REJECT' ? '审核驳回' : '要求补充资料',
      { inputPattern: /\S+/, inputErrorMessage: '原因不能为空', inputType: 'textarea' }
    )
    reason = value
  } else {
    await ElMessageBox.confirm(`确认通过工单 ${row.orderNo} 的审核？`, '审核通过', { type: 'warning' })
  }
  await reviewOrder(row.id, row.version, decision, reason)
  ElMessage.success(decision === 'APPROVE' ? '审核已通过，工单进入待派单' : '审核结果已提交')
  await load()
}

function openDetail(row: OrderView) {
  router.push({ name: 'm2-order-detail', params: { orderId: row.id } })
}

onMounted(load)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <span>待审核工单</span>
        <el-button type="primary" plain @click="load">刷新</el-button>
      </div>
    </template>

    <el-table v-loading="loading" :data="orders" border>
      <el-table-column prop="orderNo" label="工单号" min-width="190" />
      <el-table-column prop="title" label="故障标题" min-width="180" show-overflow-tooltip />
      <el-table-column prop="description" label="故障描述" min-width="240" show-overflow-tooltip />
      <el-table-column label="优先级" width="90">
        <template #default="{ row }">{{ priorityText(row.priority) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="提交时间" min-width="165">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="340" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="success" @click="review(row, 'APPROVE')">通过</el-button>
          <el-button size="small" type="danger" plain @click="review(row, 'REJECT')">驳回</el-button>
          <el-button size="small" type="warning" plain @click="review(row, 'REQUEST_INFO')">补充资料</el-button>
          <el-button size="small" @click="openDetail(row)">详情</el-button>
        </template>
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
</template>

<style scoped>
.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
