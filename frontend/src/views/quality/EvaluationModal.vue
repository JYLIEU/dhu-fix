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
  (e: 'conflict-refresh'): void
}>()

const formRef = ref<FormInstance>()
const submitting = ref(false)
const lastTraceId = ref<string | null>(null)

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
      lastTraceId.value = null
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
  if (submitting.value) return
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  lastTraceId.value = null
  try {
    await submitEvaluation(props.orderId, {
      speedScore: form.speedScore,
      attitudeScore: form.attitudeScore,
      qualityScore: form.qualityScore,
      content: form.content.trim() || undefined
    })
    ElMessage.success('评价提交成功，感谢您的反馈')
    emit('update:visible', false)
    emit('submitted')
  } catch (err: unknown) {
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 409) {
      ElMessage.warning('您已评价过该工单或状态已更新，页面将同步最新状态')
      emit('update:visible', false)
      emit('conflict-refresh')
    } else {
      lastTraceId.value = extractErrorTraceId(err)
      ElMessage.error('评价提交失败，请稍后重试')
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="`评价本次维修服务（工单 #${orderId}）`"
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
          placeholder="可选填写服务体验或改进建议（每张工单仅可评价一次）"
        />
      </el-form-item>
    </el-form>
    <div v-if="lastTraceId" class="trace-hint">
      异常排查编号：{{ lastTraceId }}（如持续异常请提供给管理员）
    </div>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" :disabled="submitting" @click="handleSubmit">提交评价</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.trace-hint {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
}
</style>
