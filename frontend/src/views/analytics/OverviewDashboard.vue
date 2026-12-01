<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import {
  downloadOverviewCsv,
  getOverviewStatistics,
  getStatisticsTrends,
  type OverviewStatistics,
  type TrendPoint
} from '@/api/analytics'
import {
  formatCurrency,
  formatMetricRatio,
  formatMinutes,
  getDefaultShanghaiDateRange
} from '@/utils/m4Formatters'

const loading = ref(false)
const exporting = ref(false)
const overview = ref<OverviewStatistics | null>(null)
const trends = ref<TrendPoint[]>([])

const trendChartEl = ref<HTMLElement | null>(null)
const categoryChartEl = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let categoryChart: echarts.ECharts | null = null

const filters = reactive({
  dateRange: getDefaultShanghaiDateRange(30) as [string, string],
  campusId: undefined as number | undefined,
  granularity: 'DAY' as 'DAY' | 'WEEK' | 'MONTH'
})

const kpiCards = computed(() => {
  const o = overview.value
  return [
    { label: '报修总量', value: o ? String(o.totalOrders) : '0', hint: `有效工单 ${o?.validOrders ?? 0}` },
    { label: '完成率', value: formatMetricRatio(o?.completionRate), hint: `已完成 ${o?.completedOrders ?? 0}` },
    { label: '自动派单成功率', value: formatMetricRatio(o?.autoDispatchSuccessRate), hint: '按 request_id 去重' },
    { label: 'SLA 达标率', value: formatMetricRatio(o?.slaComplianceRate), hint: '接单 + 维修阶段汇总' },
    { label: '平均接单耗时', value: formatMinutes(o?.avgAcceptMinutes), hint: '派单到确认接单' },
    { label: '平均维修耗时', value: formatMinutes(o?.avgRepairMinutes), hint: '不含待验收等待' },
    { label: '返修率', value: formatMetricRatio(o?.reworkRate), hint: '按唯一工单去重' },
    {
      label: '服务满意度',
      value: o?.avgSatisfactionStar != null ? `${o.avgSatisfactionStar.toFixed(2)} ★` : '暂无数据',
      hint: `有效评价样本 n=${o?.evaluationCount ?? 0}`
    },
    { label: '物料净成本', value: formatCurrency(o?.totalMaterialCost), hint: '仅统计已出库扣减退库，不含人工' }
  ]
})

function renderCharts() {
  if (trendChartEl.value) {
    if (trendChart && trendChart.getDom() !== trendChartEl.value) {
      trendChart.dispose()
      trendChart = null
    }
    if (!trendChart) trendChart = echarts.init(trendChartEl.value)
    trendChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['报修总数', '已完成数'] },
      xAxis: { type: 'category', data: trends.value.map((t) => t.timeBucket) },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        { name: '报修总数', type: 'line', smooth: true, data: trends.value.map((t) => t.totalCount) },
        { name: '已完成数', type: 'line', smooth: true, data: trends.value.map((t) => t.completedCount) }
      ]
    })
  } else if (trendChart) {
    trendChart.dispose()
    trendChart = null
  }
  const cats = overview.value?.faultCategoryDistribution ?? []
  if (categoryChartEl.value && cats.length > 0) {
    if (categoryChart && categoryChart.getDom() !== categoryChartEl.value) {
      categoryChart.dispose()
      categoryChart = null
    }
    if (!categoryChart) categoryChart = echarts.init(categoryChartEl.value)
    categoryChart.setOption({
      tooltip: { trigger: 'item', formatter: '{b}: {c} 单 ({d}%)' },
      series: [
        {
          name: '故障类型分布',
          type: 'pie',
          radius: ['42%', '70%'],
          data: cats.map((c) => ({ name: c.categoryName, value: c.orderCount }))
        }
      ]
    })
  } else if (categoryChart) {
    categoryChart.dispose()
    categoryChart = null
  }
}

async function loadData() {
  loading.value = true
  try {
    const params = {
      startDate: filters.dateRange?.[0],
      endDate: filters.dateRange?.[1],
      campusId: filters.campusId,
      granularity: filters.granularity
    }
    const [ov, tr] = await Promise.all([
      getOverviewStatistics(params),
      getStatisticsTrends(params)
    ])
    overview.value = ov
    trends.value = tr
    await nextTick()
    renderCharts()
  } finally {
    loading.value = false
  }
}

async function handleExportCsv() {
  exporting.value = true
  try {
    const start = filters.dateRange?.[0] ?? ''
    const end = filters.dateRange?.[1] ?? ''
    const blob = await downloadOverviewCsv({
      startDate: start || undefined,
      endDate: end || undefined,
      campusId: filters.campusId
    })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `dhu-fix-statistics-${start}_${end}.csv`
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('CSV 报表导出成功（已启用公式注入防护）')
  } finally {
    exporting.value = false
  }
}

function handleResize() {
  trendChart?.resize()
  categoryChart?.resize()
}

onMounted(() => {
  loadData()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  categoryChart?.dispose()
})
</script>

<template>
  <div class="overview-dashboard">
    <el-card shadow="never" style="margin-bottom: 16px">
      <div class="toolbar">
        <div class="filters">
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            :clearable="false"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
          />
          <el-input-number v-model="filters.campusId" :min="1" placeholder="校区ID(可选)" controls-position="right" />
          <el-radio-group v-model="filters.granularity" @change="loadData">
            <el-radio-button value="DAY">按日</el-radio-button>
            <el-radio-button value="WEEK">按周</el-radio-button>
            <el-radio-button value="MONTH">按月</el-radio-button>
          </el-radio-group>
          <el-button type="primary" :loading="loading" @click="loadData">查询统计</el-button>
        </div>
        <el-button type="success" plain :loading="exporting" @click="handleExportCsv">
          导出安全 CSV
        </el-button>
      </div>
    </el-card>

    <el-skeleton v-if="loading && !overview" :rows="6" animated />
    <template v-else>
      <div class="kpi-grid">
        <el-card v-for="card in kpiCards" :key="card.label" shadow="hover" class="kpi-card">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-hint">{{ card.hint }}</div>
        </el-card>
      </div>

      <el-row :gutter="16" style="margin-top: 16px">
        <el-col :xs="24" :lg="14">
          <el-card shadow="never">
            <template #header>报修与完成趋势（Asia/Shanghai 自然日切片）</template>
            <div ref="trendChartEl" class="chart-box" />
          </el-card>
        </el-col>
        <el-col :xs="24" :lg="10">
          <el-card shadow="never">
            <template #header>故障类型分布</template>
            <el-empty
              v-if="!overview || overview.faultCategoryDistribution.length === 0"
              description="暂无故障分布数据"
              :image-size="72"
            />
            <div v-else ref="categoryChartEl" class="chart-box" />
          </el-card>
        </el-col>
      </el-row>
    </template>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}
.kpi-label {
  font-size: 13px;
  color: #606266;
}
.kpi-value {
  margin: 6px 0;
  font-size: 24px;
  font-weight: 700;
  color: #1f2d3d;
}
.kpi-hint {
  font-size: 12px;
  color: #909399;
}
.chart-box {
  width: 100%;
  height: 320px;
}
</style>
