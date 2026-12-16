<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import {
  createCategory,
  createMaterial,
  listCategories,
  listMaterials,
  updateCategory,
  updateMaterial,
  type Material,
  type MaterialCategory
} from '@/api/inventory'

const auth = useAuthStore()
// 物料与分类维护仅后勤管理员、系统管理员可见/可操作，维修人员只读查询。
const canManage = computed(() => {
  const roles = auth.currentUser?.roles ?? []
  return roles.includes('LOGISTICS_ADMIN') || roles.includes('SYS_ADMIN')
})

const loading = ref(false)
const materials = ref<Material[]>([])
const categories = ref<MaterialCategory[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')
const categoryId = ref<number | undefined>()
const status = ref<number | undefined>()
const lowStockOnly = ref(false)

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  sku: '',
  categoryId: undefined as number | undefined,
  name: '',
  specification: '',
  unit: '',
  unitPrice: 0,
  safeStock: 0,
  status: 1
})

const categoryDialog = ref(false)
const newCategoryName = ref('')

async function load() {
  loading.value = true
  try {
    const result = await listMaterials({
      keyword: keyword.value || undefined,
      categoryId: categoryId.value,
      status: status.value,
      lowStockOnly: lowStockOnly.value,
      page: page.value,
      size: size.value
    })
    materials.value = result.records
    total.value = result.total
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  categories.value = await listCategories()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    sku: '',
    categoryId: categories.value[0]?.id,
    name: '',
    specification: '',
    unit: '',
    unitPrice: 0,
    safeStock: 0,
    status: 1
  })
  dialogVisible.value = true
}

function openEdit(row: Material) {
  editingId.value = row.id
  Object.assign(form, {
    sku: row.sku,
    categoryId: row.categoryId,
    name: row.name,
    specification: row.specification ?? '',
    unit: row.unit,
    unitPrice: row.unitPrice,
    safeStock: row.safeStock,
    status: row.status
  })
  dialogVisible.value = true
}

async function submit() {
  if (!form.sku || !form.name || !form.unit || !form.categoryId) {
    ElMessage.warning('请完整填写编码、名称、单位和分类')
    return
  }
  if (editingId.value === null) {
    await createMaterial({
      sku: form.sku,
      categoryId: form.categoryId,
      name: form.name,
      specification: form.specification || undefined,
      unit: form.unit,
      unitPrice: form.unitPrice,
      safeStock: form.safeStock
    })
    ElMessage.success('物料已创建')
  } else {
    await updateMaterial(editingId.value, {
      categoryId: form.categoryId,
      name: form.name,
      specification: form.specification,
      unit: form.unit,
      unitPrice: form.unitPrice,
      safeStock: form.safeStock,
      status: form.status
    })
    ElMessage.success('物料已更新')
  }
  dialogVisible.value = false
  await load()
}

async function addCategory() {
  if (!newCategoryName.value.trim()) return
  await createCategory({ name: newCategoryName.value.trim() })
  newCategoryName.value = ''
  await loadCategories()
  ElMessage.success('分类已创建')
}

async function toggleCategory(category: MaterialCategory) {
  await updateCategory(category.id, { name: category.name, status: category.status === 1 ? 0 : 1 })
  await loadCategories()
}

function categoryName(id: number) {
  return categories.value.find((item) => item.id === id)?.name ?? '-'
}

onMounted(async () => {
  await Promise.all([load(), loadCategories()])
})
</script>

<template>
  <el-card shadow="never">
    <div class="toolbar">
      <el-input v-model="keyword" placeholder="名称 / 编码 / 规格" clearable style="width: 220px" @keyup.enter="load" />
      <el-select v-model="categoryId" placeholder="全部分类" clearable style="width: 150px" @change="load">
        <el-option v-for="item in categories" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 130px" @change="load">
        <el-option label="启用" :value="1" />
        <el-option label="停用" :value="0" />
      </el-select>
      <el-checkbox v-model="lowStockOnly" @change="load">仅低库存</el-checkbox>
      <el-button type="primary" @click="load">查询</el-button>
      <el-button v-if="canManage" type="primary" plain @click="openCreate">新建物料</el-button>
      <el-button v-if="canManage" @click="categoryDialog = true">分类管理</el-button>
    </div>

    <el-table v-loading="loading" :data="materials" border>
      <el-table-column prop="sku" label="编码" width="120" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="分类" width="110">
        <template #default="{ row }">{{ categoryName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column prop="specification" label="规格" min-width="120" />
      <el-table-column prop="unit" label="单位" width="70" />
      <el-table-column prop="unitPrice" label="参考单价" width="100" />
      <el-table-column label="库存 / 安全库存" width="150">
        <template #default="{ row }">
          <el-tag :type="Number(row.stockQuantity) < Number(row.safeStock) ? 'danger' : 'success'">
            {{ row.stockQuantity }} / {{ row.safeStock }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="canManage" label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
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

    <el-dialog v-if="canManage" v-model="dialogVisible" :title="editingId ? '编辑物料' : '新建物料'" width="560px">
      <el-form label-width="100px">
        <el-form-item label="物料编码">
          <el-input v-model="form.sku" :disabled="editingId !== null" maxlength="64" />
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="form.categoryId" style="width: 100%">
            <el-option v-for="item in categories" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="form.name" maxlength="128" />
        </el-form-item>
        <el-form-item label="规格">
          <el-input v-model="form.specification" maxlength="128" />
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="form.unit" maxlength="16" />
        </el-form-item>
        <el-form-item label="参考单价">
          <el-input-number v-model="form.unitPrice" :min="0" :precision="2" />
        </el-form-item>
        <el-form-item label="安全库存">
          <el-input-number v-model="form.safeStock" :min="0" :precision="2" />
        </el-form-item>
        <el-form-item v-if="editingId !== null" label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-if="canManage" v-model="categoryDialog" title="物料分类" width="520px">
      <div class="category-add">
        <el-input v-model="newCategoryName" placeholder="新分类名称" maxlength="64" />
        <el-button type="primary" @click="addCategory">添加</el-button>
      </div>
      <el-table :data="categories" border size="small">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="name" label="名称" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="toggleCategory(row)">切换状态</el-button>
          </template>
        </el-table-column>
      </el-table>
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

.category-add {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}
</style>
