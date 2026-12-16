<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { claimOrder, listClaimableOrders, type ClaimableOrder } from '@/api/dispatch'
import { useOrderDirectoryLabels } from '@/composables/useOrderDirectoryLabels'
import { formatTime } from '@/utils/m2Formatters'

const loading = ref(false)
const claiming = ref<number | null>(null)
const orders = ref<ClaimableOrder[]>([])
const {
  ensureLoaded: ensureDirectoryLoaded,
  categoryLabel,
  locationLabel
} = useOrderDirectoryLabels()

const priorityMap: Record<string, { text: string; type: 'danger' | 'warning' | 'primary' | 'info' }> = {
  URGENT: { text: '特急', type: 'danger' },
  HIGH: { text: '紧急', type: 'warning' },
  NORMAL: { text: '普通', type: 'primary' },
  LOW: { text: '较低', type: 'info' }
}

function priorityOf(value: string) {
  return priorityMap[value] ?? { text: value, type: 'info' as const }
}

async function load() {
  loading.value = true
  try {
    orders.value = await listClaimableOrders()
  } catch (error) {
    ElMessage.error('加载抢单大厅失败，请确认当前身份为维修人员')
  } finally {
    loading.value = false
  }
}

async function claim(row: ClaimableOrder) {
  claiming.value = row.id
  try {
    const result = await claimOrder(row.id, row.version)
    if (result.assigned) {
      ElMessage.success(`抢单成功，工单 ${row.orderNo} 已派给你`)
    } else {
      ElMessage.warning(`抢单未成功：${result.outcome}`)
    }
    await load()
  } catch (error) {
    ElMessage.error('抢单失败，可能已被他人抢走，请刷新后重试')
    await load()
  } finally {
    claiming.value = null
  }
}

onMounted(() => {
  void ensureDirectoryLoaded()
  void load()
})
</script>

<template>
  <div class="claim-hall">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>抢单大厅</span>
          <div class="actions">
            <span class="hint">按优先级从高到低排序，先到先得</span>
            <el-button size="small" @click="load">刷新</el-button>
          </div>
        </div>
      </template>

      <el-table v-loading="loading" :data="orders" stripe empty-text="暂无可抢工单">
        <el-table-column prop="orderNo" label="工单号" width="180" />
        <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
        <el-table-column label="优先级" width="100">
          <template #default="{ row }">
            <el-tag :type="priorityOf(row.priority).type" size="small">
              {{ priorityOf(row.priority).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="故障类别" min-width="120">
          <template #default="{ row }">{{ categoryLabel(row.categoryId) }}</template>
        </el-table-column>
        <el-table-column label="报修位置" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ locationLabel(row.locationId) }}</template>
        </el-table-column>
        <el-table-column label="接单截止时间" width="225">
          <template #default="{ row }">{{ row.deadline ? formatTime(row.deadline) : '未设置时限' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              type="primary"
              size="small"
              :loading="claiming === row.id"
              @click="claim(row)"
            >
              抢单
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-header .actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.card-header .hint {
  color: #909399;
  font-size: 13px;
}
</style>
