<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { getMaterialCostStats, type MaterialCostStat } from '@/api/analytics'
import { formatCurrency, getDefaultShanghaiDateRange } from '@/utils/m4Formatters'

const loading = ref(false)
const rows = ref<MaterialCostStat[]>([])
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
    xAxis: { type: 'category', data: rows.value.map((r) => r.materialName) },
    yAxis: { type: 'value', name: '净成本(元)' },
    series: [{ name: '净成本', type: 'bar', data: rows.value.map((r) => r.netCost) }]
  })
}

async function loadData() {
  loading.value = true
  try {
    rows.value = await getMaterialCostStats({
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
    <template #header>
      <div class="header-row">
        <span>物料消耗净成本分析</span>
        <el-tag type="info" effect="plain">按出库锁定单价扣除退库，不含人工费</el-tag>
      </div>
    </template>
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

    <el-empty v-if="!loading && rows.length === 0" description="暂无已出库物料消耗" />
    <template v-else>
      <div ref="chartEl" style="width: 100%; height: 260px; margin-bottom: 16px" />
      <el-table :data="rows" stripe>
        <el-table-column prop="sku" label="物料编码" width="140" />
        <el-table-column prop="materialName" label="物料名称" min-width="160" />
        <el-table-column prop="unit" label="单位" width="80" />
        <el-table-column prop="netQuantity" label="净消耗量" width="120" />
        <el-table-column label="净成本（元）" width="140">
          <template #default="{ row }">{{ formatCurrency(row.netCost) }}</template>
        </el-table-column>
      </el-table>
    </template>
  </el-card>
</template>

<style scoped>
.header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
</style>
