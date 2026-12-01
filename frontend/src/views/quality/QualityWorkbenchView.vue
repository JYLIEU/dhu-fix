<script setup lang="ts">
import { reactive, watch } from 'vue'
import { useRoute } from 'vue-router'
import QualityActionPanel from './QualityActionPanel.vue'

const route = useRoute()

function parseOrderId(raw: unknown): number {
  const num = Number(raw)
  return Number.isInteger(num) && num > 0 ? num : 1024
}

const demoOrder = reactive({
  orderId: parseOrderId(route.query.orderId),
  status: 'TO_ACCEPT',
  version: 3,
  repairRound: 2,
  reporterId: 2001,
  currentUserId: 2001,
  currentUserRoles: ['REPORTER']
})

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
        <span>质量控制交互工作台（M2 工单详情页嵌入插槽预览）</span>
      </template>
      <el-form inline>
        <el-form-item label="工单ID">
          <el-input-number v-model="demoOrder.orderId" :min="1" />
        </el-form-item>
        <el-form-item label="工单状态">
          <el-select v-model="demoOrder.status" style="width: 170px">
            <el-option label="待审核 PENDING_REVIEW" value="PENDING_REVIEW" />
            <el-option label="待派单 TO_ASSIGN" value="TO_ASSIGN" />
            <el-option label="待接单 ASSIGNED" value="ASSIGNED" />
            <el-option label="维修中 PROCESSING" value="PROCESSING" />
            <el-option label="待验收 TO_ACCEPT" value="TO_ACCEPT" />
            <el-option label="待返修 REWORK" value="REWORK" />
            <el-option label="已完成 COMPLETED" value="COMPLETED" />
          </el-select>
        </el-form-item>
        <el-form-item label="版本">
          <el-input-number v-model="demoOrder.version" :min="1" />
        </el-form-item>
        <el-form-item label="维修轮次">
          <el-input-number v-model="demoOrder.repairRound" :min="1" />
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
