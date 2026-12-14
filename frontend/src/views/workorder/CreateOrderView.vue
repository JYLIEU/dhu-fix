<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules, type UploadRequestOptions } from 'element-plus'
import { createOrder, findDuplicateOrders, type OrderDuplicateView } from '@/api/orders'
import { imageSelectionError, uploadImage } from '@/api/files'
import { listActiveSkillCategories, listLocationOptions, type DictionaryItem } from '@/api/system'
import { formatTime, statusText } from '@/utils/m2Formatters'

const router = useRouter()
const formRef = ref<FormInstance>()
const submitting = ref(false)
const uploading = ref(false)
const checkingDuplicates = ref(false)
const duplicates = ref<OrderDuplicateView[]>([])
const uploadedFiles = ref<{ fileId: number; name: string }[]>([])

function newRequestKey() {
  return globalThis.crypto?.randomUUID?.() ?? `req-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

const form = reactive({
  title: '',
  description: '',
  categoryId: null as number | null,
  campusId: null as number | null,
  buildingId: null as number | null,
  locationId: null as number | null,
  priority: 'NORMAL',
  requestKey: newRequestKey()
})

const rules: FormRules = {
  title: [{ required: true, message: '请填写故障标题', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择故障类别', trigger: 'change' }],
  campusId: [{ required: true, message: '请选择校区', trigger: 'change' }],
  buildingId: [{ required: true, message: '请选择楼栋', trigger: 'change' }],
  locationId: [{ required: true, message: '请选择报修地点', trigger: 'change' }]
}

// 故障类别来自 M1 字典（仅启用项），报修位置来自 M1 位置字典的校区→楼栋→地点三级级联。
const categoryOptions = ref<DictionaryItem[]>([])
const categoryLoading = ref(false)
const categoryTotal = ref(0)
let categoryPage = 0
let categoryVersion = 0

async function loadCategories(append = false) {
  if (categoryLoading.value) return
  const version = ++categoryVersion
  const page = append ? categoryPage + 1 : 1
  categoryLoading.value = true
  try {
    const result = await listActiveSkillCategories(page)
    if (version !== categoryVersion) return
    categoryOptions.value = append ? [...categoryOptions.value, ...result.records] : result.records
    categoryPage = page
    categoryTotal.value = result.total
  } catch { /* 公共HTTP提示，保留已填表单。 */ }
  finally { if (version === categoryVersion) categoryLoading.value = false }
}

const campusOptions = ref<DictionaryItem[]>([])
const campusLoading = ref(false)
const campusTotal = ref(0)
let campusPage = 0
let campusVersion = 0

async function loadCampuses(append = false) {
  if (campusLoading.value) return
  const version = ++campusVersion
  const page = append ? campusPage + 1 : 1
  campusLoading.value = true
  try {
    const result = await listLocationOptions(page)
    if (version !== campusVersion) return
    const valid = result.records.filter((item) => item.level === 1 && item.parentId === null && item.status === 'ENABLED')
    campusOptions.value = append ? [...campusOptions.value, ...valid] : valid
    campusPage = page
    campusTotal.value = result.total
  } catch { /* 公共HTTP提示，保留已填表单。 */ }
  finally { if (version === campusVersion) campusLoading.value = false }
}

const buildingOptions = ref<DictionaryItem[]>([])
const buildingLoading = ref(false)
const buildingTotal = ref(0)
let buildingPage = 0
let buildingVersion = 0

async function loadBuildings(append = false) {
  if (buildingLoading.value || form.campusId === null) return
  const version = ++buildingVersion
  const campus = form.campusId
  const page = append ? buildingPage + 1 : 1
  buildingLoading.value = true
  try {
    const result = await listLocationOptions(page, campus)
    if (version !== buildingVersion || campus !== form.campusId) return
    const valid = result.records.filter((item) => item.level === 2 && item.parentId === campus && item.status === 'ENABLED')
    buildingOptions.value = append ? [...buildingOptions.value, ...valid] : valid
    buildingPage = page
    buildingTotal.value = result.total
  } catch { /* 公共HTTP提示，保留已填表单。 */ }
  finally { if (version === buildingVersion) buildingLoading.value = false }
}

const roomOptions = ref<DictionaryItem[]>([])
const roomLoading = ref(false)
const roomTotal = ref(0)
let roomPage = 0
let roomVersion = 0

async function loadRooms(append = false) {
  if (roomLoading.value || form.buildingId === null) return
  const version = ++roomVersion
  const building = form.buildingId
  const page = append ? roomPage + 1 : 1
  roomLoading.value = true
  try {
    const result = await listLocationOptions(page, building)
    if (version !== roomVersion || building !== form.buildingId) return
    const valid = result.records.filter((item) => item.level === 3 && item.parentId === building && item.status === 'ENABLED')
    roomOptions.value = append ? [...roomOptions.value, ...valid] : valid
    roomPage = page
    roomTotal.value = result.total
  } catch { /* 公共HTTP提示，保留已填表单。 */ }
  finally { if (version === roomVersion) roomLoading.value = false }
}

function changeCampus() {
  buildingVersion++
  roomVersion++
  form.buildingId = null
  form.locationId = null
  buildingOptions.value = []
  roomOptions.value = []
  buildingPage = 0
  roomPage = 0
  void loadBuildings()
}

function changeBuilding() {
  roomVersion++
  form.locationId = null
  roomOptions.value = []
  roomPage = 0
  void loadRooms()
}

onMounted(() => {
  void loadCategories()
  void loadCampuses()
})

async function checkDuplicates() {
  duplicates.value = []
  if (!form.title.trim() || !form.categoryId || !form.locationId) return
  checkingDuplicates.value = true
  try {
    duplicates.value = await findDuplicateOrders({
      title: form.title,
      categoryId: form.categoryId,
      locationId: form.locationId
    })
  } finally {
    checkingDuplicates.value = false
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

async function submit() {
  await formRef.value?.validate()
  const categoryId = form.categoryId
  const locationId = form.locationId
  if (categoryId === null || locationId === null) return
  submitting.value = true
  try {
    const fileIds = uploadedFiles.value.map((item) => item.fileId)
    const snapshot = await createOrder({
      title: form.title,
      description: form.description || undefined,
      categoryId,
      locationId,
      priority: form.priority,
      fileIds: fileIds.length ? fileIds : undefined,
      requestKey: form.requestKey
    })
    ElMessage.success('报修提交成功')
    await router.replace({ name: 'm2-order-detail', params: { orderId: snapshot.id } })
  } finally {
    submitting.value = false
  }
}

function resetForm() {
  formRef.value?.resetFields()
  buildingVersion++
  roomVersion++
  buildingOptions.value = []
  roomOptions.value = []
  buildingPage = 0
  roomPage = 0
  uploadedFiles.value = []
  form.requestKey = newRequestKey()
}
</script>

<template>
  <el-card shadow="never" class="create-card">
    <template #header>
      <div class="card-header">
        <span>在线报修</span>
        <span class="hint">重复点击或网络重试不会产生重复工单</span>
      </div>
    </template>

    <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" @submit.prevent>
      <el-form-item label="故障标题" prop="title">
        <el-input v-model="form.title" maxlength="255" show-word-limit placeholder="例如：3 号楼 204 宿舍空调不制冷" @blur="checkDuplicates" />
      </el-form-item>
      <el-form-item label="故障类别" prop="categoryId">
        <el-select v-model="form.categoryId" filterable :loading="categoryLoading" placeholder="选择故障类别" style="width: 100%">
          <el-option v-for="item in categoryOptions" :key="item.id" :label="item.name" :value="item.id" />
          <template #footer>
            <el-button v-if="categoryOptions.length < categoryTotal" :loading="categoryLoading" @click="loadCategories(true)">加载更多类别</el-button>
          </template>
        </el-select>
      </el-form-item>
      <el-form-item label="校区" prop="campusId">
        <el-select v-model="form.campusId" filterable :loading="campusLoading" placeholder="选择校区" style="width: 100%" @change="changeCampus">
          <el-option v-for="item in campusOptions" :key="item.id" :label="item.name" :value="item.id" />
          <template #footer>
            <el-button v-if="campusOptions.length < campusTotal" :loading="campusLoading" @click="loadCampuses(true)">加载更多校区</el-button>
          </template>
        </el-select>
      </el-form-item>
      <el-form-item label="楼栋" prop="buildingId">
        <el-select v-model="form.buildingId" filterable :loading="buildingLoading" :disabled="form.campusId === null" placeholder="先选择校区，再选择楼栋" style="width: 100%" @change="changeBuilding">
          <el-option v-for="item in buildingOptions" :key="item.id" :label="item.name" :value="item.id" />
          <template #footer>
            <el-button v-if="buildingOptions.length < buildingTotal" :loading="buildingLoading" @click="loadBuildings(true)">加载更多楼栋</el-button>
          </template>
        </el-select>
      </el-form-item>
      <el-form-item label="报修地点" prop="locationId">
        <el-select v-model="form.locationId" filterable :loading="roomLoading" :disabled="form.buildingId === null" placeholder="先选择楼栋，再选择报修地点" style="width: 100%">
          <el-option v-for="item in roomOptions" :key="item.id" :label="item.name" :value="item.id" />
          <template #footer>
            <el-button v-if="roomOptions.length < roomTotal" :loading="roomLoading" @click="loadRooms(true)">加载更多地点</el-button>
          </template>
        </el-select>
        <span class="field-hint">选项来自 M1 位置字典，仅显示启用节点</span>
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
        <div v-if="uploadedFiles.length" class="uploaded-list">
          <el-tag
            v-for="(item, index) in uploadedFiles"
            :key="item.fileId"
            closable
            @close="removeUploaded(index)"
          >{{ item.name }}（#{{ item.fileId }}）</el-tag>
        </div>
      </el-form-item>
      <el-form-item label="幂等键">
        <el-input v-model="form.requestKey" disabled>
          <template #append>
            <el-button @click="form.requestKey = newRequestKey()">重新生成</el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item v-if="duplicates.length" label="重复提醒">
        <el-alert title="发现相似未结工单，请确认是否重复报修" type="warning" :closable="false">
          <div v-for="item in duplicates" :key="item.id" class="duplicate-item">
            <el-link type="primary" @click="router.push(`/m2/orders/${item.id}`)">{{ item.orderNo }}</el-link>
            <span>{{ item.title }}</span>
            <el-tag size="small">{{ statusText(item.status) }}</el-tag>
            <span>相似度 {{ Math.round(item.similarity * 100) }}% · {{ formatTime(item.createdAt) }}</span>
          </div>
        </el-alert>
      </el-form-item>
      <el-form-item>
        <el-button :loading="checkingDuplicates" @click="checkDuplicates">检查重复工单</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">提交报修</el-button>
        <el-button :disabled="submitting" @click="resetForm">重置</el-button>
        <el-button text @click="router.push('/m2/orders')">返回工单列表</el-button>
      </el-form-item>
    </el-form>
  </el-card>
</template>

<style scoped>
.create-card {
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
