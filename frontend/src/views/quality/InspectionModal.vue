<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { submitInspection } from '@/api/evaluation'
import { extractErrorTraceId } from '@/utils/m4Formatters'

const props = defineProps<{
  visible: boolean
  orderId: number
  expectedVersion: number
  repairRound: number
}>()

const emit = defineEmits<{
  (e: 'update:visible', value: boolean): void
  (e: 'submitted', passed: boolean): void
  (e: 'conflict-refresh'): void
}>()

const formRef = ref<FormInstance>()
const submitting = ref(false)
const conflictError = ref(false)
const lastTraceId = ref<string | null>(null)

const form = reactive({
  passed: true,
  reason: ''
})

watch(
  () => props.visible,
  (open) => {
    if (open) {
      form.passed = true
      form.reason = ''
      conflictError.value = false
      lastTraceId.value = null
      formRef.value?.clearValidate('reason')
    }
  }
)

watch(
  () => form.passed,
  (passed) => {
    if (passed) {
      formRef.value?.clearValidate('reason')
    }
  }
)

const rules = computed<FormRules>(() => ({
  reason: [
    {
      validator: (_rule, value: string, callback) => {
        if (!form.passed && (!value || !value.trim())) {
          callback(new Error('验收不通过时必须填写返修原因'))
          return
        }
        if (value && value.length > 500) {
          callback(new Error('验收说明不能超过 500 字'))
          return
        }
        callback()
      },
      trigger: ['blur', 'change']
    }
  ]
}))

async function handleSubmit() {
  if (submitting.value || conflictError.value) return
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  conflictError.value = false
  lastTraceId.value = null
  try {
    await submitInspection(props.orderId, {
      expectedVersion: props.expectedVersion,
      passed: form.passed,
      reason: form.reason.trim() || undefined
    })
    ElMessage.success(form.passed ? '验收已确认通过，工单已完成' : '返修申请已提交，将重新安排处理')
    emit('update:visible', false)
    emit('submitted', form.passed)
  } catch (err: unknown) {
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 409) {
      conflictError.value = true
    } else {
      lastTraceId.value = extractErrorTraceId(err)
      ElMessage.error('提交失败，请稍后重试')
    }
  } finally {
    submitting.value = false
  }
}

function handleRefresh() {
  emit('update:visible', false)
  emit('conflict-refresh')
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="`确认验收结果（工单 #${orderId} · 第 ${repairRound} 轮）`"
    width="520px"
    @update:model-value="emit('update:visible', $event)"
  >
    <el-alert
      v-if="conflictError"
      type="warning"
      show-icon
      :closable="false"
      title="工单状态已更新，请先刷新"
      description="该工单可能已被其他人处理或本轮已完成验收，请刷新最新状态后再操作。"
      style="margin-bottom: 16px"
    >
      <template #default>
        <el-button type="primary" link @click="handleRefresh">立即刷新工单</el-button>
      </template>
    </el-alert>

    <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
      <el-form-item label="验收结论" prop="passed">
        <el-radio-group v-model="form.passed">
          <el-radio :value="true">验收通过</el-radio>
          <el-radio :value="false">不通过（申请返修）</el-radio>
        </el-radio-group>
      </el-form-item>

      <el-form-item :label="form.passed ? '验收备注' : '返修原因'" prop="reason">
        <el-input
          v-model="form.reason"
          type="textarea"
          :rows="4"
          maxlength="500"
          show-word-limit
          :placeholder="
            form.passed
              ? '可选填写对本次维修的补充说明'
              : '请描述仍存在的问题或需要返修的具体部位（必填）'
          "
        />
      </el-form-item>
    </el-form>

    <div v-if="lastTraceId" class="trace-hint">
      异常排查编号：{{ lastTraceId }}（如持续异常请提供给管理员）
    </div>

    <template #footer>
      <el-button :disabled="submitting" @click="emit('update:visible', false)">取消</el-button>
      <el-button
        :type="form.passed ? 'success' : 'warning'"
        :loading="submitting"
        :disabled="submitting || conflictError"
        @click="handleSubmit"
      >
        {{ form.passed ? '确认验收通过' : '提交返修申请' }}
      </el-button>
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
