<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type UploadRequestOptions } from 'element-plus'
import {
  acceptOrder,
  completeRepair,
  declineOrder,
  getMyTask,
  uploadRepairPhoto,
  type MaintenanceTaskView
} from '@/api/maintenance'
import {
  createMaterialRequest,
  listMaterialRequests,
  listMaterials,
  type Material,
  type MaterialRequestView
} from '@/api/inventory'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/router/authGuard'
import { deadlineLabelForStatus, formatOrderDeadline } from '@/utils/m2Formatters'
import { formatShanghaiTime as formatTime } from '@/utils/m4Formatters'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const orderId = Number(route.params.orderId)

// 跨模块回链：M4 验收工作台等来源页跳入时携带 returnTo，返回时回到来源页并保留查询参数；
// returnTo 缺失或不合法（站外、404、越权、登录页、回到当前工作台自身）时回落维修任务列表。
const returnPath = computed(() => {
  const requested = safeRedirect(router, route.query.returnTo, auth.currentUser?.roles ?? [])
  if (!requested) return '/maintenance/tasks'
  const target = router.resolve(requested)
  const backToSelf = target.name === route.name && target.params.orderId === route.params.orderId
  return backToSelf ? '/maintenance/tasks' : requested
})

const loading = ref(false)
const task = ref<MaintenanceTaskView | null>(null)
const form = ref({
  diagnosis: '',
  measures: ''
})
const fileIds = ref<number[]>([])
const requests = ref<MaterialRequestView[]>([])
const materials = ref<Material[]>([])
const requestDialog = ref(false)
const requestDetails = ref<Array<{ materialId?: number; quantity: number }>>([{ quantity: 1 }])

const progressText: Record<string, string> = {
  INSPECTING: '检查中',
  WAITING_MATERIAL: '等待材料',
  PROCESSING: '处理中',
  COMPLETED: '已完工'
}

async function loadTask() {
  loading.value = true
  try {
    task.value = await getMyTask(orderId)
  } finally {
    loading.value = false
  }
}

async function loadRequests() {
  const result = await listMaterialRequests({ orderId, page: 1, size: 50 })
  requests.value = result.records
}

async function loadMaterials() {
  const result = await listMaterials({ status: 1, page: 1, size: 100 })
  materials.value = result.records
}

async function accept() {
  if (!task.value) return
  await ElMessageBox.confirm('确认接单并开始维修？', '接单确认', { type: 'warning' })
  await acceptOrder(task.value.orderId, task.value.version)
  ElMessage.success('接单成功')
  await loadTask()
}

async function decline() {
  if (!task.value) return
  const { value } = await ElMessageBox.prompt('请填写拒单原因', '拒单', {
    inputPattern: /\S+/,
    inputErrorMessage: '拒单原因不能为空'
  })
  await declineOrder(task.value.orderId, task.value.version, value)
  ElMessage.success('已提交拒单')
  await loadTask()
}

async function complete() {
  if (!task.value) return
  if (!form.value.diagnosis.trim() || !form.value.measures.trim()) {
    ElMessage.warning('提交完成前请填写故障原因和维修措施')
    return
  }
  await ElMessageBox.confirm('提交后将进入验收环节，确认完成维修？', '提交维修结果', { type: 'warning' })
  await completeRepair(task.value.orderId, task.value.version, fileIds.value, {
    diagnosis: form.value.diagnosis || undefined,
    measures: form.value.measures || undefined
  })
  ElMessage.success('维修结果已提交')
  await loadTask()
}

async function uploadPhoto(options: UploadRequestOptions) {
  const info = await uploadRepairPhoto(options.file)
  fileIds.value.push(info.fileId)
  options.onSuccess?.(info)
}

function addRequestDetail() {
  requestDetails.value.push({ quantity: 1 })
}

function removeRequestDetail(index: number) {
  requestDetails.value.splice(index, 1)
}

async function submitMaterialRequest() {
  if (!task.value?.repairRecordId) {
    ElMessage.warning('请先接单，系统生成维修记录后才能申请物料')
    return
  }
  const details = requestDetails.value
    .filter((item) => item.materialId && item.quantity > 0)
    .map((item) => ({ materialId: item.materialId as number, quantity: item.quantity }))
  if (details.length === 0) {
    ElMessage.warning('请选择物料并填写数量')
    return
  }
  await createMaterialRequest({ repairRecordId: task.value.repairRecordId, details })
  ElMessage.success('领用申请已提交')
  requestDialog.value = false
  requestDetails.value = [{ quantity: 1 }]
  await loadRequests()
}


function statusText(status: string) {
  const map: Record<string, string> = {
    PENDING: '待审批',
    APPROVED: '已批准',
    ISSUED: '已出库',
    REJECTED: '已驳回',
    CANCELLED: '已取消'
  }
  return map[status] ?? status
}

onMounted(async () => {
  await Promise.all([loadTask(), loadRequests(), loadMaterials()])
})
</script>

<template>
  <div v-loading="loading">
    <el-page-header content="维修工作台" :data-return-path="returnPath" @back="router.push(returnPath)" />

    <el-card v-if="task" shadow="never" class="card">
      <el-descriptions :column="3" border>
        <el-descriptions-item label="工单号">{{ task.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="故障标题">{{ task.title }}</el-descriptions-item>
        <el-descriptions-item label="优先级">{{ task.priority }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ task.status }}</el-descriptions-item>
        <el-descriptions-item label="维修轮次">{{ task.repairRound }}</el-descriptions-item>
        <el-descriptions-item :label="deadlineLabelForStatus(task.status)">{{ formatOrderDeadline(task.deadline, task.status) }}</el-descriptions-item>
      </el-descriptions>

      <div class="actions">
        <el-button v-if="task.status === 'ASSIGNED'" type="primary" @click="accept">接单</el-button>
        <el-button v-if="task.status === 'ASSIGNED'" @click="decline">拒单</el-button>
        <el-button v-if="task.status === 'PROCESSING'" type="primary" @click="requestDialog = true">申请物料</el-button>
      </div>
    </el-card>

    <el-card v-if="task?.status === 'PROCESSING'" shadow="never" class="card">
      <template #header>维修过程登记</template>
      <el-form label-width="100px">
        <el-form-item label="维修子状态">
          <el-tag>{{ progressText[task.progress ?? ''] ?? task.progress ?? '-' }}</el-tag>
          <span class="progress-hint">接单后自动进入检查中，申请物料转为等待材料，审批完成回到处理中</span>
        </el-form-item>
        <el-form-item label="故障原因">
          <el-input v-model="form.diagnosis" maxlength="500" show-word-limit />
        </el-form-item>
        <el-form-item label="维修措施">
          <el-input v-model="form.measures" type="textarea" :rows="4" maxlength="4000" show-word-limit />
        </el-form-item>
        <el-form-item label="维修照片">
          <el-upload :show-file-list="false" :http-request="uploadPhoto" accept="image/jpeg,image/png">
            <el-button>上传照片</el-button>
          </el-upload>
          <el-tag v-for="id in fileIds" :key="id" class="file-tag">文件 {{ id }}</el-tag>
        </el-form-item>
        <el-form-item>
          <el-button type="success" @click="complete">提交维修完成</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="card">
      <template #header>本工单物料领用</template>
      <el-table :data="requests" border size="small">
        <el-table-column prop="id" label="领用单" width="90" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">{{ statusText(row.status) }}</template>
        </el-table-column>
        <el-table-column label="明细" min-width="300">
          <template #default="{ row }">
            <span v-for="detail in row.details" :key="detail.detailId" class="detail-item">
              {{ detail.materialName }} × {{ detail.quantity }}{{ detail.unit }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="申请时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="requestDialog" title="申请物料" width="720px">
      <el-form label-width="90px">
        <el-form-item v-for="(detail, index) in requestDetails" :key="index" label="物料">
          <el-select v-model="detail.materialId" filterable placeholder="选择物料" style="width: 320px">
            <el-option
              v-for="material in materials"
              :key="material.id"
              :label="`${material.name}（${material.sku}）库存 ${material.stockQuantity}${material.unit}`"
              :value="material.id"
            />
          </el-select>
          <el-input-number v-model="detail.quantity" :min="0.01" :precision="2" class="qty" />
          <el-button text type="danger" @click="removeRequestDetail(index)">删除</el-button>
        </el-form-item>
      </el-form>
      <el-button text type="primary" @click="addRequestDetail">添加物料</el-button>
      <template #footer>
        <el-button @click="requestDialog = false">取消</el-button>
        <el-button type="primary" @click="submitMaterialRequest">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card {
  margin-top: 16px;
}

.actions {
  margin-top: 16px;
}

.file-tag {
  margin-left: 8px;
}

.progress-hint {
  margin-left: 12px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.detail-item {
  margin-right: 12px;
}

.qty {
  margin: 0 12px;
  width: 140px;
}
</style>
