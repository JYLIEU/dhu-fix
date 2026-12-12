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
const loadError = ref<string | null>(null)
const exporting = ref(false)
const overview = ref<OverviewStatistics | null>(null)
const trends = ref<TrendPoint[]>([])
let loadSeq = 0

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
    { label: '报修总量', value: o ? String(o.totalOrders) : '0', hint: `其中有效工单 ${o?.validOrders ?? 0} 单` },
    { label: '工单完成率', value: formatMetricRatio(o?.completionRate), hint: `已完成 ${o?.completedOrders ?? 0} 单` },
    { label: '自动派单成功率', value: formatMetricRatio(o?.autoDispatchSuccessRate), hint: '系统自动分配成功的占比' },
    {
      label: '服务时限达标率',
      value: formatMetricRatio(o?.slaComplianceRate),
      hint: (() => {
        const evalCount = o?.slaEvaluatedPhaseCount ?? 0
        const finCount = o?.slaFinishedPhaseCount ?? 0
        if (finCount === 0) return '按历史阶段快照独立核验'
        if (evalCount === 0) return `已完结 ${finCount} 阶段暂无历史 SLA 快照`
        if (evalCount < finCount) return `样本 ${evalCount}/${finCount} 阶段（部分历史缺快照）`
        return `基于 ${evalCount} 个完整阶段快照`
      })()
    },
    { label: '平均接单耗时', value: formatMinutes(o?.avgAcceptMinutes), hint: '从派单到维修人员确认接单' },
    { label: '平均维修耗时', value: formatMinutes(o?.avgRepairMinutes), hint: '实际维修用时（不含等待验收）' },
    { label: '工单返修率', value: formatMetricRatio(o?.reworkRate), hint: '发生返修的工单占比' },
    {
      label: '服务满意度',
      value: o?.avgSatisfactionStar != null ? `${o.avgSatisfactionStar.toFixed(2)} 分` : '暂无数据',
      hint: `共收到 ${o?.evaluationCount ?? 0} 条有效评价`
    },
    { label: '物料消耗净成本', value: formatCurrency(o?.totalMaterialCost), hint: '已出库扣除退库后的物料费用' }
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
      tooltip: {
        trigger: 'axis',
        formatter: (params: unknown) => {
          const items = Array.isArray(params) ? params : [params]
          const idx = (items[0] as { dataIndex?: number })?.dataIndex ?? 0
          const point = trends.value[idx]
          if (!point) return ''
          const rateText = formatMetricRatio(point.completionRate)
          const validText = point.validCount ?? point.totalCount
          return `${point.timeBucket}<br/>报修总数：${point.totalCount}<br/>有效工单：${validText}<br/>已完成：${point.completedCount}<br/>完成率：${rateText}`
        }
      },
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
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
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
    if (seq !== loadSeq) return
    overview.value = ov
    trends.value = tr
    await nextTick()
    renderCharts()
  } catch {
    if (seq !== loadSeq) return
    overview.value = null
    trends.value = []
    loadError.value = '统计看板数据加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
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
    ElMessage.success('统计报表已导出（CSV 格式）')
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
          <el-input-number v-model="filters.campusId" :min="1" placeholder="校区编号（可选）" controls-position="right" />
          <el-radio-group v-model="filters.granularity" @change="loadData">
            <el-radio-button value="DAY">按日</el-radio-button>
            <el-radio-button value="WEEK">按周</el-radio-button>
            <el-radio-button value="MONTH">按月</el-radio-button>
          </el-radio-group>
          <el-button type="primary" :loading="loading" @click="loadData">查询统计</el-button>
        </div>
        <div class="toolbar-actions">
          <el-popover placement="bottom-end" :width="360" trigger="click">
            <template #reference>
              <el-button link type="info">统计口径说明</el-button>
            </template>
            <div class="metric-note">
              <p>1. 所有趋势与区间汇总均按北京时间（Asia/Shanghai）自然日统计。</p>
              <p>2. 服务时限达标率即后台 SLA 达标口径，综合评估接单与维修两阶段是否按时完成。</p>
              <p>3. 自动派单成功率按请求编号（request_id）去重，工单返修率按唯一工单去重。</p>
              <p>4. 物料消耗净成本按出库时锁定单价扣除退库金额核算，不含人工费用。</p>
              <p>5. 导出报表为标准 CSV 格式，已开启表格公式注入安全防护。</p>
            </div>
          </el-popover>
          <el-button type="success" plain :loading="exporting" @click="handleExportCsv">
            导出统计报表
          </el-button>
        </div>
      </div>
    </el-card>

    <el-skeleton v-if="loading && !overview" :rows="6" animated />
    <el-alert v-else-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="loadData">重新加载</el-button>
      </template>
    </el-alert>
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
            <template #header>
              <div class="chart-header">
                <span>报修与完工趋势</span>
                <span class="chart-sub">按北京时间统计</span>
              </div>
            </template>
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
.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}
.metric-note {
  font-size: 13px;
  color: #606266;
  line-height: 1.6;
}
.metric-note p {
  margin: 0 0 6px;
}
.metric-note p:last-child {
  margin-bottom: 0;
}
.chart-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.chart-sub {
  font-size: 12px;
  color: #909399;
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
