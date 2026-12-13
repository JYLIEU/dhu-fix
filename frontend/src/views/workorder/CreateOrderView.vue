<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules, type UploadRequestOptions } from 'element-plus'
import { createOrder, findDuplicateOrders, type OrderDuplicateView } from '@/api/orders'
import { imageSelectionError, uploadImage } from '@/api/files'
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
  categoryId: 1,
  locationId: 1,
  priority: 'NORMAL',
  requestKey: newRequestKey()
})

const rules: FormRules = {
  title: [{ required: true, message: '请填写故障标题', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择故障类别', trigger: 'change' }],
  locationId: [{ required: true, message: '请选择报修位置', trigger: 'change' }]
}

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
  submitting.value = true
  try {
    const fileIds = uploadedFiles.value.map((item) => item.fileId)
    const snapshot = await createOrder({
      title: form.title,
      description: form.description || undefined,
      categoryId: form.categoryId,
      locationId: form.locationId,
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
        <el-input-number v-model="form.categoryId" :min="1" controls-position="right" />
        <span class="field-hint">M1 字典接入后替换为类别下拉框</span>
      </el-form-item>
      <el-form-item label="报修位置" prop="locationId">
        <el-input-number v-model="form.locationId" :min="1" controls-position="right" />
        <span class="field-hint">M1 校区位置树接入后替换为级联选择</span>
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
