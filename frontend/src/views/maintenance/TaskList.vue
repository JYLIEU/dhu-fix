<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { acceptOrder, declineOrder, listMyTasks, type MaintenanceTaskView } from '@/api/maintenance'

const router = useRouter()
const loading = ref(false)
const tasks = ref<MaintenanceTaskView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const status = ref('')

const statusText: Record<string, string> = {
  ASSIGNED: '待接单',
  PROCESSING: '维修中',
  TO_ACCEPT: '待验收'
}

const progressText: Record<string, string> = {
  INSPECTING: '现场勘察中',
  WAITING_MATERIAL: '等待领料',
  PROCESSING: '维修施工中',
  COMPLETED: '已完工'
}

async function load() {
  loading.value = true
  try {
    const result = await listMyTasks({ status: status.value || undefined, page: page.value, size: size.value })
    tasks.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

async function accept(task: MaintenanceTaskView) {
  await ElMessageBox.confirm(`确认接单：${task.orderNo}？`, '接单确认', { type: 'warning' })
  await acceptOrder(task.orderId, task.version)
  ElMessage.success('接单成功')
  await load()
}

async function decline(task: MaintenanceTaskView) {
  const { value } = await ElMessageBox.prompt('请填写拒单原因', '拒单', {
    inputPattern: /\S+/,
    inputErrorMessage: '拒单原因不能为空'
  })
  await declineOrder(task.orderId, task.version, value)
  ElMessage.success('已提交拒单')
  await load()
}

function openWorkspace(task: MaintenanceTaskView) {
  router.push({ name: 'repair-workspace', params: { orderId: task.orderId } })
}

function formatTime(value?: string) {
  return value ? new Date(value).toLocaleString() : '-'
}

onMounted(load)
</script>

<template>
  <el-card shadow="never">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 160px" @change="load">
        <el-option label="待接单" value="ASSIGNED" />
        <el-option label="维修中" value="PROCESSING" />
        <el-option label="待验收" value="TO_ACCEPT" />
      </el-select>
      <el-button type="primary" plain @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="tasks" border>
      <el-table-column prop="orderNo" label="工单号" min-width="160" />
      <el-table-column prop="title" label="故障标题" min-width="180" />
      <el-table-column prop="priority" label="优先级" width="100" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">{{ statusText[row.status] ?? row.status }}</template>
      </el-table-column>
      <el-table-column prop="repairRound" label="轮次" width="70" />
      <el-table-column label="维修子状态" width="120">
        <template #default="{ row }">{{ progressText[row.progress] ?? row.progress }}</template>
      </el-table-column>
      <el-table-column label="SLA 截止" min-width="170">
        <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="240" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'ASSIGNED'" size="small" type="primary" @click="accept(row)">接单</el-button>
          <el-button v-if="row.status === 'ASSIGNED'" size="small" @click="decline(row)">拒单</el-button>
          <el-button v-if="row.status !== 'ASSIGNED'" size="small" type="success" plain @click="openWorkspace(row)">工作台</el-button>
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
.toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
