<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listSlaRules, publishSlaRule, type SlaRuleItem } from '@/api/sla'
import { formatShanghaiTime } from '@/utils/m4Formatters'

const loading = ref(false)
const rules = ref<SlaRuleItem[]>([])
const enabledOnly = ref(true)
const dialogVisible = ref(false)
const submitting = ref(false)

const form = reactive({
  priority: 'URGENT' as 'URGENT' | 'HIGH' | 'NORMAL',
  acceptMinutes: 15,
  repairMinutes: 120
})

async function fetchRules() {
  loading.value = true
  try {
    rules.value = await listSlaRules({ enabledOnly: enabledOnly.value || undefined })
  } finally {
    loading.value = false
  }
}

function openPublish(row: SlaRuleItem) {
  form.priority = row.priority
  form.acceptMinutes = row.acceptMinutes
  form.repairMinutes = row.repairMinutes
  dialogVisible.value = true
}

async function handlePublish() {
  try {
    await ElMessageBox.confirm(
      '发布新版本 SLA 规则仅对之后新进入接单/维修阶段的工单生效，不会追溯修改已在途工单的截止时间快照，确认发布？',
      '发布 SLA 新版本',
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
    ElMessage.success(`已发布 ${next.priority} v${next.version}`)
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
        <span>SLA 时限规则版本管理</span>
        <div class="right-tools">
          <el-switch v-model="enabledOnly" active-text="仅看当前生效版本" @change="fetchRules" />
        </div>
      </div>
    </template>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      title="版本隔离策略：只有系统管理员（SYS_ADMIN）可发布递增新版本，后勤管理员仅可只读查阅。"
      style="margin-bottom: 16px"
    />

    <el-table v-loading="loading" :data="rules" stripe>
      <el-table-column prop="priority" label="工单优先级" width="120" />
      <el-table-column prop="version" label="版本号" width="90">
        <template #default="{ row }">v{{ row.version }}</template>
      </el-table-column>
      <el-table-column prop="acceptMinutes" label="接单时限（分钟）" width="150" />
      <el-table-column prop="repairMinutes" label="维修时限（分钟）" width="150" />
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
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.enabled" type="primary" link @click="openPublish(row)">
            发布新版本
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="`发布 ${form.priority} 新版 SLA 规则`" width="420px">
      <el-form label-width="120px">
        <el-form-item label="接单时限(分钟)">
          <el-input-number v-model="form.acceptMinutes" :min="1" />
        </el-form-item>
        <el-form-item label="维修时限(分钟)">
          <el-input-number v-model="form.repairMinutes" :min="1" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handlePublish">确认发布</el-button>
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
</style>
