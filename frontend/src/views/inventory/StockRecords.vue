<script setup lang="ts">
import { formatShanghaiTime as formatTime, shanghaiPickerTimeToUtc } from '@/utils/m4Formatters'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  inbound,
  listLowStock,
  listMaterials,
  listStockRecords,
  type Material,
  type StockRecordView
} from '@/api/inventory'

const loading = ref(false)
const records = ref<StockRecordView[]>([])
const materials = ref<Material[]>([])
const lowStockMaterials = ref<Material[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const materialId = ref<number | undefined>()
const movementType = ref('')
const dateRange = ref<[string, string] | null>(null)

const inboundDialog = ref(false)
const inboundForm = reactive({
  materialId: undefined as number | undefined,
  quantity: 1,
  unitPrice: undefined as number | undefined,
  operationKey: ''
})

async function load() {
  loading.value = true
  try {
    const result = await listStockRecords({
      materialId: materialId.value,
      movementType: movementType.value || undefined,
      from: shanghaiPickerTimeToUtc(dateRange.value?.[0]),
      to: shanghaiPickerTimeToUtc(dateRange.value?.[1]),
      page: page.value,
      size: size.value
    })
    records.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

async function loadMaterials() {
  const result = await listMaterials({ page: 1, size: 100 })
  materials.value = result.records
}

async function loadLowStock() {
  lowStockMaterials.value = await listLowStock()
}

function openInbound() {
  inboundForm.materialId = undefined
  inboundForm.quantity = 1
  inboundForm.unitPrice = undefined
  inboundForm.operationKey = `IN-${Date.now()}`
  inboundDialog.value = true
}

async function submitInbound() {
  if (!inboundForm.materialId) {
    ElMessage.warning('请选择物料')
    return
  }
  await inbound({
    materialId: inboundForm.materialId,
    quantity: inboundForm.quantity,
    unitPrice: inboundForm.unitPrice,
    operationKey: inboundForm.operationKey
  })
  ElMessage.success('入库成功')
  inboundDialog.value = false
  await Promise.all([load(), loadMaterials(), loadLowStock()])
}

function movementText(type: string) {
  const map: Record<string, string> = { INBOUND: '入库', OUTBOUND: '出库', RETURN: '退库' }
  return map[type] ?? type
}

function movementTypeTag(type: string) {
  if (type === 'INBOUND') return 'success'
  if (type === 'OUTBOUND') return 'danger'
  return 'warning'
}


onMounted(async () => {
  await Promise.all([load(), loadMaterials(), loadLowStock()])
})
</script>

<template>
  <el-card shadow="never" class="card">
    <template #header>安全库存预警</template>
    <el-empty v-if="lowStockMaterials.length === 0" description="暂无低库存物料" />
    <el-tag v-for="item in lowStockMaterials" :key="item.id" type="danger" class="alert-tag">
      {{ item.name }}：{{ item.stockQuantity }}{{ item.unit }} / 安全 {{ item.safeStock }}
    </el-tag>
  </el-card>

  <el-card shadow="never" class="card">
    <div class="toolbar">
      <el-select v-model="materialId" placeholder="全部物料" clearable filterable style="width: 200px" @change="load">
        <el-option v-for="item in materials" :key="item.id" :label="`${item.name}（${item.sku}）`" :value="item.id" />
      </el-select>
      <el-select v-model="movementType" placeholder="全部类型" clearable style="width: 130px" @change="load">
        <el-option label="入库" value="INBOUND" />
        <el-option label="出库" value="OUTBOUND" />
        <el-option label="退库" value="RETURN" />
      </el-select>
      <el-date-picker
        v-model="dateRange"
        type="datetimerange"
        value-format="YYYY-MM-DDTHH:mm:ss"
        range-separator="至"
        start-placeholder="开始时间（北京时间）"
        end-placeholder="结束时间（北京时间）"
        @change="load"
      />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button type="primary" plain @click="openInbound">入库登记</el-button>
    </div>

    <el-table v-loading="loading" :data="records" border>
      <el-table-column prop="materialName" label="物料" min-width="140" />
      <el-table-column prop="sku" label="编码" width="120" />
      <el-table-column label="类型" width="90">
        <template #default="{ row }">
          <el-tag :type="movementTypeTag(row.movementType)">{{ movementText(row.movementType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="变动数量" width="110">
        <template #default="{ row }">{{ row.quantityDelta }}</template>
      </el-table-column>
      <el-table-column prop="unitPrice" label="历史单价" width="110" />
      <el-table-column prop="balanceAfter" label="变动后余额" width="120" />
      <el-table-column prop="operationKey" label="幂等键" min-width="180" />
      <el-table-column prop="operatorId" label="操作人" width="90" />
      <el-table-column label="时间" min-width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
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

  <el-dialog v-model="inboundDialog" title="物料入库" width="520px">
    <el-form label-width="100px">
      <el-form-item label="物料">
        <el-select v-model="inboundForm.materialId" filterable style="width: 100%">
          <el-option
            v-for="item in materials"
            :key="item.id"
            :label="`${item.name}（${item.sku}）当前库存 ${item.stockQuantity}${item.unit}`"
            :value="item.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="入库数量">
        <el-input-number v-model="inboundForm.quantity" :min="0.01" :precision="2" />
      </el-form-item>
      <el-form-item label="入库单价">
        <el-input-number v-model="inboundForm.unitPrice" :min="0" :precision="2" placeholder="留空使用物料参考单价" />
      </el-form-item>
      <el-form-item label="幂等键">
        <el-input v-model="inboundForm.operationKey" maxlength="128" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="inboundDialog = false">取消</el-button>
      <el-button type="primary" @click="submitInbound">确认入库</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.card {
  margin-bottom: 16px;
}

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

.alert-tag {
  margin: 0 8px 8px 0;
}
</style>
