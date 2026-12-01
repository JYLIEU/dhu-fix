<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { getWorkerEfficiency, type WorkerEfficiency } from '@/api/analytics'
import { formatMetricRatio, formatMinutes, getDefaultShanghaiDateRange } from '@/utils/m4Formatters'

const loading = ref(false)
const rows = ref<WorkerEfficiency[]>([])
const chartEl = ref<HTMLElement | null>(null)
let chart: echarts.ECharts | null = null

const filters = reactive({
  dateRange: getDefaultShanghaiDateRange(30) as [string, string],
  campusId: undefined as number | undefined
})

function renderChart() {
  if (!chartEl.value || rows.value.length === 0) {
    if (chart) {
      chart.dispose()
      chart = null
    }
    return
  }
  if (chart && chart.getDom() !== chartEl.value) {
    chart.dispose()
    chart = null
  }
  if (!chart) chart = echarts.init(chartEl.value)
  chart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['平均接单(分)', '平均维修(分)'] },
    xAxis: { type: 'category', data: rows.value.map((r) => `档案#${r.workerId}`) },
    yAxis: { type: 'value' },
    series: [
      { name: '平均接单(分)', type: 'bar', data: rows.value.map((r) => r.avgAcceptMinutes ?? 0) },
      { name: '平均维修(分)', type: 'bar', data: rows.value.map((r) => r.avgRepairMinutes ?? 0) }
    ]
  })
}

async function loadData() {
  loading.value = true
  try {
    rows.value = await getWorkerEfficiency({
      startDate: filters.dateRange?.[0],
      endDate: filters.dateRange?.[1],
      campusId: filters.campusId
    })
    await nextTick()
    renderChart()
  } finally {
    loading.value = false
  }
}

function onResize() {
  chart?.resize()
}

onMounted(() => {
  loadData()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
})
</script>

<template>
  <el-card shadow="never">
    <template #header>维修人员效率与质量排行</template>
    <div class="filters">
      <el-date-picker
        v-model="filters.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        :clearable="false"
        range-separator="至"
      />
      <el-input-number v-model="filters.campusId" :min="1" placeholder="校区ID(可选)" controls-position="right" />
      <el-button type="primary" :loading="loading" @click="loadData">查询</el-button>
    </div>

    <el-empty v-if="!loading && rows.length === 0" description="暂无维修人员效率数据" />
    <template v-else>
      <div ref="chartEl" style="width: 100%; height: 280px; margin-bottom: 16px" />
      <el-table :data="rows" stripe>
        <el-table-column prop="workerId" label="维修档案ID" width="120" />
        <el-table-column prop="finishedRoundCount" label="完工轮次" width="110" />
        <el-table-column label="平均接单耗时" width="140">
          <template #default="{ row }">{{ formatMinutes(row.avgAcceptMinutes) }}</template>
        </el-table-column>
        <el-table-column label="平均维修耗时" width="140">
          <template #default="{ row }">{{ formatMinutes(row.avgRepairMinutes) }}</template>
        </el-table-column>
        <el-table-column label="返修率" width="110">
          <template #default="{ row }">{{ formatMetricRatio(row.reworkRate) }}</template>
        </el-table-column>
        <el-table-column label="满意度（样本）" min-width="160">
          <template #default="{ row }">
            {{
              row.avgSatisfactionStar != null
                ? `${row.avgSatisfactionStar.toFixed(2)} ★ (n=${row.evaluationCount})`
                : '暂无评价 (n=0)'
            }}
          </template>
        </el-table-column>
      </el-table>
    </template>
  </el-card>
</template>

<style scoped>
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
</style>
