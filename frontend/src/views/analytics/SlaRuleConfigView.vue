<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listSlaRules, publishSlaRule, type SlaRuleItem } from '@/api/sla'
import { useAuthStore } from '@/stores/auth'
import { formatRuleDuration, formatShanghaiTime, formatSlaPriority, isSysAdmin } from '@/utils/m4Formatters'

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
  acceptMinutes: 15,
  repairMinutes: 120
})

const priorityLabel = computed(() => formatSlaPriority(form.priority).label)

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
  form.acceptMinutes = row.acceptMinutes
  form.repairMinutes = row.repairMinutes
  dialogVisible.value = true
}

async function handlePublish() {
  if (!canEditRules.value || submitting.value) return
  try {
    await ElMessageBox.confirm(
      `新调整的「${priorityLabel.value}」时限标准仅对后续新进入接单或维修阶段的工单生效，不会更改已在途工单的截止时间，确认发布？`,
      '确认调整服务时限标准',
      { type: 'warning' }
    )
  } catch {
    return
  }
  submitting.value = true
  try {
    const next = await publishSlaRule({
      priority: form.priority,
      acceptMinutes: form.acceptMinutes,
      repairMinutes: form.repairMinutes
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
          <span>服务时限标准配置</span>
          <el-tooltip
            content="后台采用 SLA 规则版本化管理，历史版本自动归档以保证统计口径一致"
            placement="top"
          >
            <span class="tech-note">（版本机制说明）</span>
          </el-tooltip>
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
      title="权限与生效说明：系统管理员可调整并发布新标准，后勤管理员仅可查看。新标准仅对后续新进入接单或维修阶段的工单生效，不影响已在途工单。"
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

    <el-table v-else v-loading="loading" :data="rules" stripe>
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

    <el-dialog v-model="dialogVisible" :title="`调整「${priorityLabel}」工单服务时限标准`" width="460px">
      <el-form label-width="130px">
        <el-form-item label="接单时限（分钟）">
          <div class="input-with-hint">
            <el-input-number v-model="form.acceptMinutes" :min="1" />
            <span class="duration-preview">约 {{ formatRuleDuration(form.acceptMinutes) }}</span>
          </div>
        </el-form-item>
        <el-form-item label="维修时限（分钟）">
          <div class="input-with-hint">
            <el-input-number v-model="form.repairMinutes" :min="1" />
            <span class="duration-preview">约 {{ formatRuleDuration(form.repairMinutes) }}</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="handlePublish">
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
.tech-note {
  font-size: 12px;
  color: #909399;
  cursor: help;
}
.input-with-hint {
  display: flex;
  align-items: center;
  gap: 10px;
}
.duration-preview {
  font-size: 12px;
  color: #909399;
}
</style>
