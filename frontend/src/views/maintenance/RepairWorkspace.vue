<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type UploadRequestOptions } from 'element-plus'
import {
  acceptOrder,
  completeRepair,
  declineOrder,
  getMyTask,
  saveRepairProgress,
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

const route = useRoute()
const router = useRouter()
const orderId = Number(route.params.orderId)

const loading = ref(false)
const task = ref<MaintenanceTaskView | null>(null)
const form = ref({
  progress: 'PROCESSING',
  diagnosis: '',
  measures: ''
})
const fileIds = ref<number[]>([])
const requests = ref<MaterialRequestView[]>([])
const materials = ref<Material[]>([])
const requestDialog = ref(false)
const requestDetails = ref<Array<{ materialId?: number; quantity: number }>>([{ quantity: 1 }])

const progressOptions = [
  { label: '检查中', value: 'INSPECTING' },
  { label: '等待材料', value: 'WAITING_MATERIAL' },
  { label: '处理中', value: 'PROCESSING' }
]

async function loadTask() {
  loading.value = true
  try {
    task.value = await getMyTask(orderId)
    form.value.progress = task.value.progress ?? 'PROCESSING'
    form.value.diagnosis = task.value.progress ? form.value.diagnosis : ''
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

async function saveProgress() {
  if (!task.value) return
  if (!form.value.progress && !form.value.diagnosis && !form.value.measures) {
    ElMessage.warning('至少填写一项维修过程信息')
    return
  }
  await saveRepairProgress(task.value.orderId, {
    expectedVersion: task.value.version,
    progress: form.value.progress,
    diagnosis: form.value.diagnosis || undefined,
    measures: form.value.measures || undefined,
    fileIds: fileIds.value
  })
  ElMessage.success('维修过程已保存')
  await loadTask()
}

async function complete() {
  if (!task.value) return
  await ElMessageBox.confirm('提交后将进入验收环节，确认完成维修？', '提交维修结果', { type: 'warning' })
  await completeRepair(task.value.orderId, task.value.version, fileIds.value)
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

function formatTime(value?: string) {
  return value ? new Date(value).toLocaleString() : '-'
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
    <el-page-header content="维修工作台" @back="router.push('/maintenance/tasks')" />

    <el-card v-if="task" shadow="never" class="card">
      <el-descriptions :column="3" border>
        <el-descriptions-item label="工单号">{{ task.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="故障标题">{{ task.title }}</el-descriptions-item>
        <el-descriptions-item label="优先级">{{ task.priority }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ task.status }}</el-descriptions-item>
        <el-descriptions-item label="维修轮次">{{ task.repairRound }}</el-descriptions-item>
        <el-descriptions-item label="SLA 截止">{{ formatTime(task.deadline) }}</el-descriptions-item>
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
          <el-select v-model="form.progress" style="width: 240px">
            <el-option v-for="item in progressOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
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
          <el-button type="primary" @click="saveProgress">保存过程</el-button>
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
      <el-button class="link" text type="primary" @click="router.push({ path: '/inventory/requests', query: { orderId: String(orderId) } })">
        前往领用单管理
      </el-button>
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

.detail-item {
  margin-right: 12px;
}

.link {
  margin-top: 12px;
}

.qty {
  margin: 0 12px;
  width: 140px;
}
</style>
