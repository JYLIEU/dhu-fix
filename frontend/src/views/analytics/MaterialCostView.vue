<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { getMaterialCostStats, type MaterialCostStat } from '@/api/analytics'
import { formatCurrency, getDefaultShanghaiDateRange } from '@/utils/m4Formatters'
import CampusScopeSelect from './CampusScopeSelect.vue'

const loading = ref(false)
const loadError = ref<string | null>(null)
const rows = ref<MaterialCostStat[]>([])
const chartEl = ref<HTMLElement | null>(null)
let chart: echarts.ECharts | null = null
let loadSeq = 0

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
    yAxis: { type: 'value', name: '消耗成本（元）' },
    series: [{ name: '物料净成本', type: 'bar', data: rows.value.map((r) => r.netCost) }]
  })
}

async function loadData() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const res = await getMaterialCostStats({
      startDate: filters.dateRange?.[0],
      endDate: filters.dateRange?.[1],
      campusId: filters.campusId
    })
    if (seq !== loadSeq) return
    rows.value = res
    await nextTick()
    renderChart()
  } catch {
    if (seq !== loadSeq) return
    rows.value = []
    loadError.value = '物料成本数据加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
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
        <span>物料成本分析</span>
        <el-tooltip content="按出库时锁定单价核算，已扣除退库数量对应金额" placement="top">
          <el-tag type="info" effect="plain" style="cursor: help">已扣除退库金额，不含人工费用</el-tag>
        </el-tooltip>
      </div>
    </template>
    <div class="filters">
      <el-date-picker
        v-model="filters.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        :clearable="false"
        range-separator="至"
        start-placeholder="开始日期（北京时间）"
        end-placeholder="结束日期（北京时间）"
      />
      <CampusScopeSelect v-model="filters.campusId" />
      <el-button type="primary" :loading="loading" @click="loadData">查询</el-button>
    </div>

    <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="loadData">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="!loading && rows.length === 0" description="所选时间段内暂无物料消耗记录" />
    <template v-else>
      <div ref="chartEl" style="width: 100%; height: 260px; margin-bottom: 16px" />
      <el-table :data="rows" stripe>
        <el-table-column prop="sku" label="物料编码" width="140" />
        <el-table-column prop="materialName" label="物料名称" min-width="160" />
        <el-table-column prop="unit" label="单位" width="80" />
        <el-table-column prop="netQuantity" label="实际消耗量" width="120" />
        <el-table-column label="成本金额" width="140">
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
