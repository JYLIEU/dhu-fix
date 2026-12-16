<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules, type UploadRequestOptions } from 'element-plus'
import {
  getOrder,
  listOrderAttachments,
  updateOrder,
  type OrderAttachmentView,
  type OrderView
} from '@/api/orders'
import { imageSelectionError, uploadImage } from '@/api/files'
import { useAuthStore } from '@/stores/auth'
import { useDictionaryNames } from '@/composables/useDictionaryNames'
import { positiveQueryInteger } from '@/utils/m4Navigation'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const orderId = computed(() => positiveQueryInteger(route.params.orderId) ?? 0)
const { categoryItems, locationItems, loadPromise } = useDictionaryNames()

const formRef = ref<FormInstance>()
const submitting = ref(false)
const uploading = ref(false)
const loading = ref(false)
const pageError = ref('')
const order = ref<OrderView>()
const existingAttachments = ref<OrderAttachmentView[]>([])
const uploadedFiles = ref<{ fileId: number; name: string }[]>([])

const form = reactive({
  title: '',
  description: '',
  categoryId: null as number | null,
  campusId: null as number | null,
  buildingId: null as number | null,
  locationId: null as number | null,
  priority: 'NORMAL'
})

const rules: FormRules = {
  title: [{ required: true, message: '请填写故障标题', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择故障类别', trigger: 'change' }],
  campusId: [{ required: true, message: '请选择校区', trigger: 'change' }],
  buildingId: [{ required: true, message: '请选择楼栋', trigger: 'change' }],
  locationId: [{ required: true, message: '请选择报修地点', trigger: 'change' }]
}

// 编辑页直接使用会话级全量字典构建选项，避免分页加载缺口导致已选值缺少标签。
const categoryOptions = computed(() => categoryItems.value)
const campusOptions = computed(() =>
  locationItems.value.filter((item) => item.level === 1 && item.parentId === null && item.status === 'ENABLED')
)
const buildingOptions = computed(() =>
  locationItems.value.filter((item) => item.level === 2 && item.parentId === form.campusId && item.status === 'ENABLED')
)
const roomOptions = computed(() =>
  locationItems.value.filter((item) => item.level === 3 && item.parentId === form.buildingId && item.status === 'ENABLED')
)

const editable = computed(
  () => !!order.value
    && order.value.status === 'NEED_INFO'
    && order.value.reporterId === (authStore.currentUser?.userId ?? 0)
)

function changeCampus() {
  form.buildingId = null
  form.locationId = null
}

function changeBuilding() {
  form.locationId = null
}

async function loadOrder() {
  if (!orderId.value) {
    pageError.value = '工单 ID 无效'
    return
  }
  loading.value = true
  try {
    const detail = await getOrder(orderId.value)
    order.value = detail
    try {
      existingAttachments.value = await listOrderAttachments(orderId.value)
    } catch {
      existingAttachments.value = []
    }
    form.title = detail.title
    form.description = detail.description ?? ''
    form.categoryId = detail.categoryId
    form.priority = detail.priority
    form.locationId = detail.locationId
    // 由地点反查楼栋与校区，完成三级级联回显
    const room = locationItems.value.find((item) => item.id === detail.locationId)
    const building = room?.parentId != null
      ? locationItems.value.find((item) => item.id === room.parentId)
      : undefined
    form.buildingId = building?.id ?? null
    form.campusId = building?.parentId ?? detail.campusId ?? null
    if (!editable.value) {
      pageError.value = order.value.status !== 'NEED_INFO'
        ? '工单当前状态不支持编辑，仅被退回补充资料的工单可编辑'
        : '仅报修人本人可编辑该工单'
    }
  } catch {
    order.value = undefined
    pageError.value = '工单加载失败，请返回详情页重试'
  } finally {
    loading.value = false
  }
}

async function handleUpload(options: UploadRequestOptions) {
  const file = options.file as File
  const error = imageSelectionError(file)
  if (error) {
    ElMessage.warning(error)
    throw new Error(error)
  }
  uploading.value = true
  try {
    const info = await uploadImage(file)
    uploadedFiles.value.push({ fileId: info.fileId, name: file.name })
    options.onSuccess(info)
    ElMessage.success(`已上传：${file.name}`)
  } finally {
    uploading.value = false
  }
}

function removeUploaded(index: number) {
  uploadedFiles.value.splice(index, 1)
}

function detailPath() {
  const returnTo = route.query.returnTo
  if (typeof returnTo === 'string' && returnTo.startsWith('/m2/orders/')) return returnTo
  return orderId.value ? `/m2/orders/${orderId.value}` : '/m2/orders'
}

async function submit() {
  if (!order.value) return
  await formRef.value?.validate()
  const categoryId = form.categoryId
  const locationId = form.locationId
  if (categoryId === null || locationId === null) return
  submitting.value = true
  try {
    const fileIds = uploadedFiles.value.map((item) => item.fileId)
    await updateOrder(order.value.id, {
      title: form.title,
      description: form.description || undefined,
      categoryId,
      locationId,
      priority: form.priority,
      fileIds: fileIds.length ? fileIds : undefined,
      expectedVersion: order.value.version
    })
    ElMessage.success('工单内容已保存，请在详情页补充说明后重新提交审核')
    await router.replace(detailPath())
  } finally {
    submitting.value = false
  }
}

function backToDetail() {
  router.push(detailPath())
}

onMounted(async () => {
  await loadPromise
  await loadOrder()
})
</script>

<template>
  <div v-loading="loading">
    <el-result v-if="pageError" icon="warning" :title="pageError">
      <template #extra>
        <el-button type="primary" @click="backToDetail">返回工单详情</el-button>
      </template>
    </el-result>
    <el-card v-if="order && editable" shadow="never" class="edit-card">
      <template #header>
        <div class="card-header">
          <span>编辑工单（被退回补充资料）</span>
          <span class="hint">保存只更新内容，不改变审核状态；重新审核需在详情页提交</span>
        </div>
      </template>

      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" @submit.prevent>
        <el-form-item label="故障标题" prop="title">
          <el-input v-model="form.title" maxlength="255" show-word-limit placeholder="例如：3 号楼 204 宿舍空调不制冷" />
        </el-form-item>
        <el-form-item label="故障类别" prop="categoryId">
          <el-select v-model="form.categoryId" filterable placeholder="选择故障类别" style="width: 100%">
            <el-option v-for="item in categoryOptions" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="校区" prop="campusId">
          <el-select v-model="form.campusId" filterable placeholder="选择校区" style="width: 100%" @change="changeCampus">
            <el-option v-for="item in campusOptions" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="楼栋" prop="buildingId">
          <el-select
            v-model="form.buildingId"
            filterable
            :disabled="form.campusId === null"
            placeholder="先选择校区，再选择楼栋"
            style="width: 100%"
            @change="changeBuilding"
          >
            <el-option v-for="item in buildingOptions" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="报修地点" prop="locationId">
          <el-select
            v-model="form.locationId"
            filterable
            :disabled="form.buildingId === null"
            placeholder="先选择楼栋，再选择报修地点"
            style="width: 100%"
          >
            <el-option v-for="item in roomOptions" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="优先级">
          <el-radio-group v-model="form.priority">
            <el-radio-button value="LOW">低</el-radio-button>
            <el-radio-button value="NORMAL">普通</el-radio-button>
            <el-radio-button value="HIGH">紧急</el-radio-button>
            <el-radio-button value="URGENT">特急</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="故障描述">
          <el-input v-model="form.description" type="textarea" :rows="5" maxlength="5000" show-word-limit placeholder="请描述故障现象、发生时间和影响范围" />
        </el-form-item>
        <el-form-item label="附件">
          <div class="attachment-field">
            <el-upload
              :show-file-list="false"
              :http-request="handleUpload"
              :disabled="uploading"
              accept="image/jpeg,image/png"
            >
              <el-button :loading="uploading">上传图片</el-button>
            </el-upload>
            <span class="field-hint">仅支持 JPEG/PNG，单张不超过 5 MiB</span>
          </div>
          <div v-if="existingAttachments.length" class="field-hint existing-hint">
            已有报修附件 {{ existingAttachments.length }} 个，本次新增不会删除原有附件
          </div>
          <div v-if="uploadedFiles.length" class="uploaded-list">
            <el-tag
              v-for="(item, index) in uploadedFiles"
              :key="item.fileId"
              closable
              @close="removeUploaded(index)"
            >{{ item.name }}（#{{ item.fileId }}）</el-tag>
          </div>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="submit">保存修改</el-button>
          <el-button :disabled="submitting" @click="backToDetail">返回详情</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<style scoped>
.edit-card {
  max-width: 900px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.hint,
.field-hint {
  color: #909399;
  font-size: 13px;
}

.field-hint {
  margin-left: 12px;
}

.existing-hint {
  margin-left: 0;
  margin-top: 8px;
}

.attachment-field {
  display: flex;
  align-items: center;
}

.uploaded-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}
</style>
