<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import QualityActionPanel from './QualityActionPanel.vue'

const route = useRoute()

function parseOrderId(raw: unknown): number {
  const num = Number(raw)
  return Number.isInteger(num) && num > 0 ? num : 1024
}

type RolePreset = 'REPORTER' | 'WORKER' | 'LOGISTICS_ADMIN' | 'SYS_ADMIN'

const ROLE_PRESET_MAP: Record<RolePreset, { userId: number; roles: string[] }> = {
  REPORTER: { userId: 2001, roles: ['REPORTER'] },
  WORKER: { userId: 3001, roles: ['WORKER'] },
  LOGISTICS_ADMIN: { userId: 1002, roles: ['LOGISTICS_ADMIN'] },
  SYS_ADMIN: { userId: 1001, roles: ['SYS_ADMIN'] }
}

const activeRolePreset = ref<RolePreset>('REPORTER')

const demoOrder = reactive({
  orderId: parseOrderId(route.query.orderId),
  status: 'TO_ACCEPT',
  version: 3,
  repairRound: 2,
  reporterId: 2001,
  currentUserId: 2001,
  currentUserRoles: ['REPORTER']
})

function handleRolePresetChange(preset: RolePreset) {
  const next = ROLE_PRESET_MAP[preset]
  demoOrder.currentUserId = next.userId
  demoOrder.currentUserRoles = [...next.roles]
}

watch(
  () => route.query.orderId,
  (val) => {
    if (val !== undefined) {
      demoOrder.orderId = parseOrderId(val)
    }
  }
)

function handleStateChanged(passed?: boolean) {
  if (demoOrder.status === 'TO_ACCEPT') {
    demoOrder.status = passed === false ? 'REWORK' : 'COMPLETED'
    demoOrder.version += 1
  }
}
</script>

<template>
  <div class="quality-workbench">
    <el-card shadow="never" style="margin-bottom: 16px">
      <template #header>
        <div class="workbench-header">
          <span>验收与评价工作台</span>
          <el-tag size="small" type="info" effect="plain">独立联调预览入口</el-tag>
        </div>
      </template>

      <div class="workbench-tip">
        当前为独立验收、催办与评价功能预览页，待工单详情页联调完成后将直接嵌入工单详情。可切换不同角色与工单状态体验对应权限视图。
      </div>

      <el-form inline>
        <el-form-item label="工单编号">
          <el-input-number v-model="demoOrder.orderId" :min="1" />
        </el-form-item>
        <el-form-item label="体验身份">
          <el-select v-model="activeRolePreset" style="width: 170px" @change="handleRolePresetChange">
            <el-option label="普通报修用户（本人）" value="REPORTER" />
            <el-option label="维修人员" value="WORKER" />
            <el-option label="后勤管理员" value="LOGISTICS_ADMIN" />
            <el-option label="系统管理员" value="SYS_ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="工单状态">
          <el-select v-model="demoOrder.status" style="width: 150px">
            <el-option label="待审核" value="PENDING_REVIEW" />
            <el-option label="待派单" value="TO_ASSIGN" />
            <el-option label="待接单" value="ASSIGNED" />
            <el-option label="维修中" value="PROCESSING" />
            <el-option label="待验收" value="TO_ACCEPT" />
            <el-option label="待返修协调" value="REWORK" />
            <el-option label="已完成" value="COMPLETED" />
          </el-select>
        </el-form-item>
        <el-form-item label="维修轮次">
          <el-input-number v-model="demoOrder.repairRound" :min="1" />
        </el-form-item>
        <el-form-item>
          <template #label>
            <el-tooltip content="仅用于测试并发冲突拦截（乐观锁版本）" placement="top">
              <span class="version-label">数据版本</span>
            </el-tooltip>
          </template>
          <el-input-number v-model="demoOrder.version" :min="1" />
        </el-form-item>
      </el-form>
    </el-card>

    <QualityActionPanel
      :order-id="demoOrder.orderId"
      :status="demoOrder.status"
      :version="demoOrder.version"
      :repair-round="demoOrder.repairRound"
      :reporter-id="demoOrder.reporterId"
      :current-user-id="demoOrder.currentUserId"
      :current-user-roles="demoOrder.currentUserRoles"
      @state-changed="handleStateChanged"
    />
  </div>
</template>

<style scoped>
.workbench-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.workbench-tip {
  margin-bottom: 14px;
  font-size: 13px;
  color: #606266;
}
.version-label {
  border-bottom: 1px dashed #909399;
  cursor: help;
}
</style>
