<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listSlaRules, publishSlaRule, type SlaRuleItem } from '@/api/sla'
import { useAuthStore } from '@/stores/auth'
import {
  formatRuleDuration,
  formatShanghaiTime,
  formatSlaPriority,
  isSysAdmin,
  MAX_SLA_RULE_MINUTES,
  parseSlaRuleMinutes
} from '@/utils/m4Formatters'

const authStore = useAuthStore()
const canEditRules = computed(() => isSysAdmin(authStore.currentUser?.roles ?? []))

const loading = ref(false)
const loadError = ref<string | null>(null)
const rules = ref<SlaRuleItem[]>([])
const enabledOnly = ref(true)
const dialogVisible = ref(false)
const submitting = ref(false)
let loadSeq = 0

const form = reactive({
  priority: 'URGENT' as 'URGENT' | 'HIGH' | 'NORMAL',
  acceptMinutes: '',
  repairMinutes: ''
})

const priorityLabel = computed(() => formatSlaPriority(form.priority).label)

const invalidMinutesMessage = `请输入 1 至 ${MAX_SLA_RULE_MINUTES.toLocaleString('zh-CN')} 分钟的整数`
const acceptMinutes = computed(() => parseSlaRuleMinutes(form.acceptMinutes))
const repairMinutes = computed(() => parseSlaRuleMinutes(form.repairMinutes))
const canPublish = computed(() => acceptMinutes.value !== undefined && repairMinutes.value !== undefined)

async function fetchRules() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const res = await listSlaRules({ enabledOnly: enabledOnly.value || undefined })
    if (seq !== loadSeq) return
    rules.value = res
  } catch {
    if (seq !== loadSeq) return
    rules.value = []
    loadError.value = '服务时限标准加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function openPublish(row: SlaRuleItem) {
  if (!canEditRules.value) return
  form.priority = row.priority
  form.acceptMinutes = String(row.acceptMinutes)
  form.repairMinutes = String(row.repairMinutes)
  dialogVisible.value = true
}

async function handlePublish() {
  const accept = acceptMinutes.value
  const repair = repairMinutes.value
  if (!canEditRules.value || submitting.value || accept === undefined || repair === undefined) return
  const priority = form.priority
  submitting.value = true
  try {
    await ElMessageBox.confirm(
      `接单时限为 ${formatRuleDuration(accept)}，维修时限为 ${formatRuleDuration(repair)}。工单下一次进入接单或维修阶段时采用「${priorityLabel.value}」新标准。确认发布？`,
      '确认调整服务时限标准',
      { type: 'warning' }
    )
    const next = await publishSlaRule({
      priority,
      acceptMinutes: accept,
      repairMinutes: repair
    })
    ElMessage.success(`已发布「${formatSlaPriority(next.priority).label}」第 ${next.version} 版标准`)
    dialogVisible.value = false
    fetchRules()
  } catch {
    // 错误提示已由 http 响应拦截器统一处理
  } finally {
    submitting.value = false
  }
}

onMounted(fetchRules)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-row">
        <div class="header-title">
          <span>服务时限标准</span>
        </div>
        <div class="right-tools">
          <el-tag v-if="!canEditRules" size="small" type="info" effect="plain">只读视图</el-tag>
          <el-switch v-model="enabledOnly" active-text="仅看当前生效版本" @change="fetchRules" />
        </div>
      </div>
    </template>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      title="工单进入接单或维修阶段时，按当时生效的标准确定该阶段截止时间。"
      style="margin-bottom: 16px"
    />

    <el-alert
      v-if="loadError"
      type="error"
      show-icon
      :closable="false"
      :title="loadError"
      style="margin-bottom: 16px"
    >
      <template #default>
        <el-button type="primary" link @click="fetchRules">重新加载</el-button>
      </template>
    </el-alert>

    <el-table v-else v-loading="loading" :data="rules" empty-text="暂无已配置的服务时限标准" stripe>
      <el-table-column label="工单优先级" width="130">
        <template #default="{ row }">
          <el-tag :type="formatSlaPriority(row.priority).tagType" size="small">
            {{ formatSlaPriority(row.priority).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="版本" width="100">
        <template #default="{ row }">第 {{ row.version }} 版</template>
      </el-table-column>
      <el-table-column label="接单时限" width="170">
        <template #default="{ row }">{{ formatRuleDuration(row.acceptMinutes) }}</template>
      </el-table-column>
      <el-table-column label="维修时限" width="190">
        <template #default="{ row }">{{ formatRuleDuration(row.repairMinutes) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
            {{ row.enabled ? '生效中' : '历史版本' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column v-if="canEditRules" label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.enabled" type="primary" link @click="openPublish(row)">
            调整标准
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="`调整「${priorityLabel}」工单服务时限标准`"
      :close-on-click-modal="!submitting"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
      width="min(460px, 92vw)"
    >
      <el-form label-width="130px">
        <el-form-item label="接单时限（分钟）" :error="acceptMinutes === undefined ? invalidMinutesMessage : undefined">
          <div class="input-with-hint">
            <el-input v-model="form.acceptMinutes" inputmode="numeric" :disabled="submitting" />
            <span v-if="acceptMinutes !== undefined" class="duration-preview">{{ formatRuleDuration(acceptMinutes) }}</span>
          </div>
        </el-form-item>
        <el-form-item label="维修时限（分钟）" :error="repairMinutes === undefined ? invalidMinutesMessage : undefined">
          <div class="input-with-hint">
            <el-input v-model="form.repairMinutes" inputmode="numeric" :disabled="submitting" />
            <span v-if="repairMinutes !== undefined" class="duration-preview">{{ formatRuleDuration(repairMinutes) }}</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting || !canPublish" @click="handlePublish">
          确认发布新标准
        </el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped>
.header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.right-tools {
  display: flex;
  align-items: center;
  gap: 10px;
}
.input-with-hint {
  display: flex;
  width: 100%;
  flex-direction: column;
  align-items: start;
}
.duration-preview {
  font-size: 12px;
  color: #909399;
}
</style>
