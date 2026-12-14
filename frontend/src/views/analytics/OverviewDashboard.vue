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
  listActiveSkillCategories,
  listLocationOptions,
  type DictionaryItem
} from '@/api/system'
import {
  formatCurrency,
  formatMetricRatio,
  formatMinutes,
  formatOrderStatus,
  getDefaultShanghaiDateRange
} from '@/utils/m4Formatters'

const loading = ref(false)
const loadError = ref<string | null>(null)
const exporting = ref(false)
const overview = ref<OverviewStatistics | null>(null)
const trends = ref<TrendPoint[]>([])
const campusOptions = ref<DictionaryItem[]>([])
const categoryOptions = ref<DictionaryItem[]>([])
let loadSeq = 0

const trendChartEl = ref<HTMLElement | null>(null)
const categoryChartEl = ref<HTMLElement | null>(null)
const statusChartEl = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let categoryChart: echarts.ECharts | null = null
let statusChart: echarts.ECharts | null = null

const filters = reactive({
  dateRange: getDefaultShanghaiDateRange(30) as [string, string],
  campusId: undefined as number | undefined,
  categoryId: undefined as number | undefined,
  granularity: 'DAY' as 'DAY' | 'WEEK' | 'MONTH'
})

const kpiCards = computed(() => {
  const o = overview.value
  return [
    { label: '报修总量', value: o ? String(o.totalOrders) : '0', hint: `其中有效工单 ${o?.validOrders ?? 0} 单` },
    { label: '待处理工单', value: String(o?.pendingOrders ?? 0), hint: '待审核 / 补充资料 / 待派单 / 待接单' },
    { label: '维修中工单', value: String(o?.processingOrders ?? 0), hint: `待验收 ${o?.toAcceptOrders ?? 0} 单 · 待返修 ${o?.reworkOrders ?? 0} 单` },
    { label: '工单完成率', value: formatMetricRatio(o?.completionRate), hint: `已完成 ${o?.completedOrders ?? 0} 单 · 已撤销 ${o?.cancelledOrders ?? 0} / 已驳回 ${o?.rejectedOrders ?? 0}` },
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

  const statuses = overview.value?.statusDistribution ?? []
  if (statusChartEl.value && statuses.length > 0) {
    if (statusChart && statusChart.getDom() !== statusChartEl.value) {
      statusChart.dispose()
      statusChart = null
    }
    if (!statusChart) statusChart = echarts.init(statusChartEl.value)
    statusChart.setOption({
      tooltip: {
        trigger: 'axis',
        formatter: (params: unknown) => {
          const items = Array.isArray(params) ? params : [params]
          const idx = (items[0] as { dataIndex?: number })?.dataIndex ?? 0
          const st = statuses[idx]
          if (!st) return ''
          return `${formatOrderStatus(st.status).label} (${st.status})<br/>工单数：${st.orderCount} 单<br/>占比：${formatMetricRatio(st.ratioPercent)}`
        }
      },
      xAxis: {
        type: 'category',
        data: statuses.map((s) => formatOrderStatus(s.status).label)
      },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        {
          name: '工单状态数量',
          type: 'bar',
          barMaxWidth: 42,
          data: statuses.map((s) => s.orderCount)
        }
      ]
    })
  } else if (statusChart) {
    statusChart.dispose()
    statusChart = null
  }
}

async function loadFilterDictionaries() {
  try {
    const [locRes, catRes] = await Promise.allSettled([
      listLocationOptions(1),
      listActiveSkillCategories(1)
    ])
    if (locRes.status === 'fulfilled') {
      campusOptions.value = (locRes.value.records ?? []).filter((item) => item.level === 1 || item.parentId === null)
    }
    if (catRes.status === 'fulfilled') {
      categoryOptions.value = catRes.value.records ?? []
    }
  } catch {
    // 字典加载失败不阻塞统计主流程，管理员仍可直接查看当前范围汇总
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
      categoryId: filters.categoryId,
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
  } catch (err: unknown) {
    if (seq !== loadSeq) return
    overview.value = null
    trends.value = []
    const status = (err as { response?: { status?: number } })?.response?.status
    loadError.value = status === 403 ? '您无权查看所选校区的统计数据' : '统计看板数据加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function resetFilters() {
  filters.dateRange = getDefaultShanghaiDateRange(30)
  filters.campusId = undefined
  filters.categoryId = undefined
  filters.granularity = 'DAY'
  loadData()
}

async function handleExportCsv() {
  exporting.value = true
  try {
    const start = filters.dateRange?.[0] ?? ''
    const end = filters.dateRange?.[1] ?? ''
    const blob = await downloadOverviewCsv({
      startDate: start || undefined,
      endDate: end || undefined,
      campusId: filters.campusId,
      categoryId: filters.categoryId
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
  statusChart?.resize()
}

onMounted(() => {
  loadFilterDictionaries()
  loadData()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  categoryChart?.dispose()
  statusChart?.dispose()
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
          <el-select
            v-if="campusOptions.length > 0"
            v-model="filters.campusId"
            placeholder="全部授权校区"
            clearable
            style="width: 170px"
          >
            <el-option
              v-for="c in campusOptions"
              :key="c.id"
              :label="`${c.name} (#${c.id})`"
              :value="c.id"
            />
          </el-select>
          <el-input-number
            v-else
            v-model="filters.campusId"
            :min="1"
            placeholder="校区编号（可选）"
            controls-position="right"
          />
          <el-select
            v-model="filters.categoryId"
            placeholder="全部报修类型"
            clearable
            style="width: 160px"
          >
            <el-option
              v-for="cat in categoryOptions"
              :key="cat.id"
              :label="cat.name"
              :value="cat.id"
            />
          </el-select>
          <el-radio-group v-model="filters.granularity" @change="loadData">
            <el-radio-button value="DAY">按日</el-radio-button>
            <el-radio-button value="WEEK">按周</el-radio-button>
            <el-radio-button value="MONTH">按月</el-radio-button>
          </el-radio-group>
          <el-button type="primary" :loading="loading" @click="loadData">查询统计</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
        <div class="toolbar-actions">
          <el-popover placement="bottom-end" :width="380" trigger="click">
            <template #reference>
              <el-button link type="info">统计口径说明</el-button>
            </template>
            <div class="metric-note">
              <p>1. 所有趋势与区间汇总均按北京时间（Asia/Shanghai）自然日（工单创建时间）统计。</p>
              <p>2. 校区归属按工单保存的校区快照（campus_id）隔离；未回填历史空校区不隐式归属局部校区。</p>
              <p>3. 已完成、待处理、维修中、待验收、待返修、已撤销与已驳回均保留独立计数，不混合计算。</p>
              <p>4. 自动派单成功率按请求编号（request_id）去重，工单返修率按唯一工单去重。</p>
              <p>5. 物料消耗净成本按出库时锁定单价扣除退库金额核算，不含人工费用。</p>
              <p>6. 导出报表为标准 CSV 格式，已开启表格公式注入安全防护。</p>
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

      <el-card shadow="never" style="margin-top: 16px">
        <template #header>
          <div class="chart-header">
            <span>工单独立状态分布</span>
            <span class="chart-sub">各业务状态独立计数，不合并口径</span>
          </div>
        </template>
        <el-empty
          v-if="!overview || !overview.statusDistribution || overview.statusDistribution.length === 0"
          description="暂无工单状态分布数据"
          :image-size="72"
        />
        <div v-else ref="statusChartEl" class="chart-box" />
      </el-card>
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
