<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { submitEvaluation } from '@/api/evaluation'
import { extractErrorTraceId } from '@/utils/m4Formatters'

const props = defineProps<{
  visible: boolean
  orderId: number
}>()

const emit = defineEmits<{
  (e: 'update:visible', value: boolean): void
  (e: 'submitted'): void
}>()

const formRef = ref<FormInstance>()
const submitting = ref(false)

const form = reactive({
  speedScore: 5,
  attitudeScore: 5,
  qualityScore: 5,
  content: ''
})

watch(
  () => props.visible,
  (open) => {
    if (open) {
      form.speedScore = 5
      form.attitudeScore = 5
      form.qualityScore = 5
      form.content = ''
    }
  }
)

const rules: FormRules = {
  speedScore: [{ required: true, type: 'number', min: 1, max: 5, message: '请为响应速度评分', trigger: 'change' }],
  attitudeScore: [{ required: true, type: 'number', min: 1, max: 5, message: '请为服务态度评分', trigger: 'change' }],
  qualityScore: [{ required: true, type: 'number', min: 1, max: 5, message: '请为维修质量评分', trigger: 'change' }],
  content: [{ max: 1000, message: '评价内容不能超过 1000 字', trigger: 'blur' }]
}

async function handleSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    await submitEvaluation(props.orderId, {
      speedScore: form.speedScore,
      attitudeScore: form.attitudeScore,
      qualityScore: form.qualityScore,
      content: form.content.trim() || undefined
    })
    ElMessage.success('感谢您的评价')
    emit('update:visible', false)
    emit('submitted')
  } catch (err: unknown) {
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 409) {
      ElMessage.warning('该工单已完成评价或状态已更新，请刷新后查看')
      emit('update:visible', false)
      emit('submitted')
    } else {
      const traceId = extractErrorTraceId(err)
      if (traceId) {
        ElMessage.error(`评价提交失败（追踪号：${traceId}）`)
      }
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="`服务质量评价（工单 #${orderId}）`"
    width="480px"
    @update:model-value="emit('update:visible', $event)"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
      <el-form-item label="响应速度" prop="speedScore">
        <el-rate v-model="form.speedScore" show-score />
      </el-form-item>
      <el-form-item label="服务态度" prop="attitudeScore">
        <el-rate v-model="form.attitudeScore" show-score />
      </el-form-item>
      <el-form-item label="维修质量" prop="qualityScore">
        <el-rate v-model="form.qualityScore" show-score />
      </el-form-item>
      <el-form-item label="文字评价" prop="content">
        <el-input
          v-model="form.content"
          type="textarea"
          :rows="4"
          maxlength="1000"
          show-word-limit
          placeholder="可选填写服务体验或建议（每张工单仅可评价一次）"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleSubmit">提交评价</el-button>
    </template>
  </el-dialog>
</template>
