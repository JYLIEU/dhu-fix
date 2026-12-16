<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import {
  createMaterialRequest,
  listMaterialRequests,
  listMaterials,
  outboundMaterialRequest,
  returnMaterial,
  reviewMaterialRequest,
  type Material,
  type MaterialRequestDetailView,
  type MaterialRequestView
} from '@/api/inventory'

const route = useRoute()
const auth = useAuthStore()
// 领用物料后端仅限维修人员（RoleGuard.requireWorker），非维修人员不显示新建领用单入口。
const canRequest = computed(() => (auth.currentUser?.roles ?? []).includes('WORKER'))
const loading = ref(false)
const requests = ref<MaterialRequestView[]>([])
const materials = ref<Material[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const status = ref('')
const orderId = ref<number | undefined>(route.query.orderId ? Number(route.query.orderId) : undefined)

const createDialog = ref(false)
const createForm = reactive({
  repairRecordId: route.query.repairRecordId ? Number(route.query.repairRecordId) : undefined as number | undefined,
  details: [{ materialId: undefined as number | undefined, quantity: 1 }]
})

const returnDialog = ref(false)
const returnForm = reactive({
  requestId: 0,
  materialId: undefined as number | undefined,
  quantity: 1,
  reason: ''
})

const statusText: Record<string, string> = {
  PENDING: '待审批',
  APPROVED: '已批准',
  ISSUED: '已出库',
  REJECTED: '已驳回',
  CANCELLED: '已取消'
}

const statusType: Record<string, string> = {
  PENDING: 'warning',
  APPROVED: 'primary',
  ISSUED: 'success',
  REJECTED: 'info',
  CANCELLED: 'info'
}

async function load() {
  loading.value = true
  try {
    const result = await listMaterialRequests({
      status: status.value || undefined,
      orderId: orderId.value,
      page: page.value,
      size: size.value
    })
    requests.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

async function loadMaterials() {
  const result = await listMaterials({ status: 1, page: 1, size: 100 })
  materials.value = result.records
}

async function approve(row: MaterialRequestView) {
  await ElMessageBox.confirm(`通过领用单 #${row.id} 的审批？审批不会扣减库存。`, '审批通过', { type: 'warning' })
  await reviewMaterialRequest(row.id, true)
  ElMessage.success('已批准')
  await load()
}

async function reject(row: MaterialRequestView) {
  const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回领用单', {
    inputPattern: /\S+/,
    inputErrorMessage: '驳回原因不能为空'
  })
  await reviewMaterialRequest(row.id, false, value)
  ElMessage.success('已驳回')
  await load()
}

async function outbound(row: MaterialRequestView) {
  await ElMessageBox.confirm('确认出库？将按明细一次性扣减库存，任一物料不足会整体回滚。', '确认出库', {
    type: 'warning'
  })
  await outboundMaterialRequest(row.id)
  ElMessage.success('出库成功')
  await load()
}

function openReturn(row: MaterialRequestView) {
  returnForm.requestId = row.id
  returnForm.materialId = undefined
  returnForm.quantity = 1
  returnForm.reason = ''
  returnDialog.value = true
}

const selectedRequest = computed(() => requests.value.find((item) => item.id === returnForm.requestId))
const returnableDetails = computed(() =>
  (selectedRequest.value?.details ?? []).filter(
    (detail) => Number(detail.quantity) > Number(detail.returnedQty)
  )
)
const currentReturnDetail = computed(() =>
  selectedRequest.value?.details.find((detail) => detail.materialId === returnForm.materialId)
)

async function submitReturn() {
  if (!returnForm.materialId) {
    ElMessage.warning('请选择退库物料')
    return
  }
  await returnMaterial(returnForm.requestId, {
    materialId: returnForm.materialId,
    quantity: returnForm.quantity,
    operationKey: `RET-${returnForm.requestId}-${returnForm.materialId}-${Date.now()}`,
    reason: returnForm.reason || undefined
  })
  ElMessage.success('退库成功')
  returnDialog.value = false
  await load()
}

function addDetail() {
  createForm.details.push({ materialId: undefined, quantity: 1 })
}

function removeDetail(index: number) {
  createForm.details.splice(index, 1)
}

async function submitCreate() {
  if (!createForm.repairRecordId) {
    ElMessage.warning('请填写维修记录 ID')
    return
  }
  const details = createForm.details
    .filter((item) => item.materialId && item.quantity > 0)
    .map((item) => ({ materialId: item.materialId as number, quantity: item.quantity }))
  if (details.length === 0) {
    ElMessage.warning('请选择物料')
    return
  }
  await createMaterialRequest({ repairRecordId: createForm.repairRecordId, details })
  ElMessage.success('领用单已提交')
  createDialog.value = false
  createForm.details = [{ materialId: undefined, quantity: 1 }]
  await load()
}

function formatTime(value?: string) {
  return value ? new Date(value).toLocaleString() : '-'
}

onMounted(async () => {
  await Promise.all([load(), loadMaterials()])
})
</script>

<template>
  <el-card shadow="never">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 150px" @change="load">
        <el-option label="待审批" value="PENDING" />
        <el-option label="已批准" value="APPROVED" />
        <el-option label="已出库" value="ISSUED" />
        <el-option label="已驳回" value="REJECTED" />
      </el-select>
      <el-input-number v-model="orderId" :min="1" :controls="false" placeholder="工单 ID" />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button type="primary" plain v-if="canRequest" @click="createDialog = true">新建领用单</el-button>
    </div>

    <el-table v-loading="loading" :data="requests" border>
      <el-table-column type="expand">
        <template #default="{ row }">
          <el-table :data="row.details" size="small" border class="detail-table">
            <el-table-column prop="materialName" label="物料" />
            <el-table-column prop="sku" label="编码" width="120" />
            <el-table-column label="申请数量" width="110">
              <template #default="{ row: detail }">{{ detail.quantity }}{{ detail.unit }}</template>
            </el-table-column>
            <el-table-column label="已退" width="100">
              <template #default="{ row: detail }">{{ detail.returnedQty }}</template>
            </el-table-column>
            <el-table-column label="净消耗" width="100">
              <template #default="{ row: detail }">{{ detail.consumedQty }}</template>
            </el-table-column>
            <el-table-column label="出库单价" width="110">
              <template #default="{ row: detail }">{{ detail.issueUnitPrice ?? '-' }}</template>
            </el-table-column>
          </el-table>
        </template>
      </el-table-column>
      <el-table-column prop="id" label="领用单" width="90" />
      <el-table-column prop="orderId" label="工单" width="90" />
      <el-table-column prop="repairRecordId" label="维修记录" width="100" />
      <el-table-column prop="requesterId" label="申请人" width="100" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status]">{{ statusText[row.status] ?? row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="申请时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="240" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PENDING'" size="small" type="success" @click="approve(row)">批准</el-button>
          <el-button v-if="row.status === 'PENDING'" size="small" type="danger" plain @click="reject(row)">驳回</el-button>
          <el-button v-if="row.status === 'APPROVED'" size="small" type="primary" @click="outbound(row)">确认出库</el-button>
          <el-button v-if="row.status === 'ISSUED'" size="small" @click="openReturn(row)">退库</el-button>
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

    <el-dialog v-if="canRequest" v-model="createDialog" title="新建领用单" width="720px">
      <el-form label-width="110px">
        <el-form-item label="维修记录 ID">
          <el-input-number v-model="createForm.repairRecordId" :min="1" :controls="false" />
        </el-form-item>
        <el-form-item v-for="(detail, index) in createForm.details" :key="index" label="物料">
          <el-select v-model="detail.materialId" filterable placeholder="选择物料" style="width: 340px">
            <el-option
              v-for="material in materials"
              :key="material.id"
              :label="`${material.name}（${material.sku}）库存 ${material.stockQuantity}${material.unit}`"
              :value="material.id"
            />
          </el-select>
          <el-input-number v-model="detail.quantity" :min="0.01" :precision="2" class="qty" />
          <el-button text type="danger" @click="removeDetail(index)">删除</el-button>
        </el-form-item>
      </el-form>
      <el-button text type="primary" @click="addDetail">添加物料</el-button>
      <template #footer>
        <el-button @click="createDialog = false">取消</el-button>
        <el-button type="primary" @click="submitCreate">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="returnDialog" title="物料退库" width="520px">
      <el-form label-width="100px">
        <el-form-item label="物料">
          <el-select v-model="returnForm.materialId" placeholder="选择退库物料" style="width: 100%">
            <el-option
              v-for="detail in returnableDetails"
              :key="detail.detailId"
              :label="`${detail.materialName}（可退 ${Number(detail.quantity) - Number(detail.returnedQty)}）`"
              :value="detail.materialId"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="退库数量">
          <el-input-number
            v-model="returnForm.quantity"
            :min="0.01"
            :max="currentReturnDetail ? Number(currentReturnDetail.quantity) - Number(currentReturnDetail.returnedQty) : undefined"
            :precision="2"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="returnForm.reason" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="returnDialog = false">取消</el-button>
        <el-button type="primary" @click="submitReturn">确认退库</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}

.detail-table {
  margin: 8px 20px;
}

.qty {
  margin: 0 12px;
  width: 140px;
}
</style>
