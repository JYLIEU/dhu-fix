<script setup lang="ts">
import type { AcceptanceRecord } from '@/api/evaluation'
import { formatShanghaiTime } from '@/utils/m4Formatters'

defineProps<{
  records: AcceptanceRecord[]
  loading?: boolean
  error?: string | null
  currentRound?: number
}>()

const emit = defineEmits<{
  (e: 'retry'): void
}>()
</script>

<template>
  <el-card shadow="never" class="rework-timeline-card">
    <template #header>
      <div class="header-row">
        <span>验收与返修记录</span>
        <div class="header-tags">
          <el-tag v-if="currentRound" size="small" type="primary" effect="plain">
            当前第 {{ currentRound }} 轮
          </el-tag>
          <el-tag size="small" type="info">共 {{ records.length }} 条记录</el-tag>
        </div>
      </div>
    </template>

    <el-skeleton v-if="loading" :rows="3" animated />
    <el-alert v-else-if="error" type="error" show-icon :closable="false" :title="error">
      <template #default>
        <el-button type="primary" link @click="emit('retry')">重试</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="records.length === 0" description="暂无验收记录" :image-size="64" />
    <el-timeline v-else>
      <el-timeline-item
        v-for="item in records"
        :key="item.id"
        :type="item.passed ? 'success' : 'danger'"
        :timestamp="formatShanghaiTime(item.createdAt)"
      >
        <div class="round-title">
          <strong>第 {{ item.repairRound }} 轮</strong>
          <el-tag :type="item.passed ? 'success' : 'danger'" size="small">
            {{ item.passed ? '验收通过' : '不通过，已申请返修' }}
          </el-tag>
        </div>
        <div class="reason-text">
          {{ item.reason ? item.reason : item.passed ? '报修人已确认验收通过' : '未填写返修说明' }}
        </div>
      </el-timeline-item>
    </el-timeline>
  </el-card>
</template>

<style scoped>
.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.header-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}
.round-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}
.reason-text {
  color: #606266;
  font-size: 13px;
}
</style>
