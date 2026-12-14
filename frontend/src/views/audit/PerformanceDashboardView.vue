<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { getPerformanceDashboard, type PerformanceDashboard } from '@/api/audit'
import {
  formatAuditAction,
  formatAuditOutcome,
  formatAuditTarget,
  formatMetricRatio,
  formatShanghaiTime
} from '@/utils/m4Formatters'

const loading = ref(false)
const loadError = ref<string | null>(null)
const dashboard = ref<PerformanceDashboard | null>(null)
let loadSeq = 0

const trendChartEl = ref<HTMLElement | null>(null)
const actionChartEl = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let actionChart: echarts.ECharts | null = null

const query = reactive({
  timeRange: [] as string[],
  slowThresholdMs: 500
})

const summaryCards = computed(() => {
  const s = dashboard.value?.summary
  return [
    {
      label: '审计采样请求总数',
      value: s ? String(s.totalCount) : '0',
      hint: `成功 ${s?.successCount ?? 0} · 失败 ${s?.failedCount ?? 0} · 回滚 ${s?.rolledBackCount ?? 0}`
    },
    {
      label: '异常/回滚占比',
      value: formatMetricRatio(s?.failureRatePercent),
      hint: '基于真实 operation_log 样本计算'
    },
    {
      label: '平均接口耗时',
      value: s?.avgDurationMs != null ? `${s.avgDurationMs.toFixed(2)} ms` : '暂无数据',
      hint: s?.maxDurationMs != null ? `峰值 ${s.maxDurationMs} ms` : '暂无峰值数据'
    },
    {
      label: '慢操作次数',
      value: s ? String(s.slowCount) : '0',
      hint: `耗时 ≥ ${dashboard.value?.slowThresholdMs ?? query.slowThresholdMs} ms`
    }
  ]
})

function renderCharts() {
  const trends = dashboard.value?.dailyTrends ?? []
  if (trendChartEl.value && trends.length > 0) {
    if (trendChart && trendChart.getDom() !== trendChartEl.value) {
      trendChart.dispose()
      trendChart = null
    }
    if (!trendChart) trendChart = echarts.init(trendChartEl.value)
    trendChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['请求总数', '平均耗时(ms)', '慢操作数'] },
      xAxis: { type: 'category', data: trends.map((t) => t.timeBucket) },
      yAxis: [
        { type: 'value', name: '次数', minInterval: 1 },
        { type: 'value', name: '耗时(ms)' }
      ],
      series: [
        { name: '请求总数', type: 'bar', barMaxWidth: 32, data: trends.map((t) => t.totalCount) },
        {
          name: '平均耗时(ms)',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          data: trends.map((t) => t.avgDurationMs ?? 0)
        },
        { name: '慢操作数', type: 'bar', barMaxWidth: 24, data: trends.map((t) => t.slowCount) }
      ]
    })
  } else if (trendChart) {
    trendChart.dispose()
    trendChart = null
  }

  const actions = dashboard.value?.actionStats ?? []
  if (actionChartEl.value && actions.length > 0) {
    if (actionChart && actionChart.getDom() !== actionChartEl.value) {
      actionChart.dispose()
      actionChart = null
    }
    if (!actionChart) actionChart = echarts.init(actionChartEl.value)
    actionChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['平均耗时(ms)', '最大耗时(ms)'] },
      xAxis: {
        type: 'category',
        data: actions.map((a) => formatAuditAction(a.action)),
        axisLabel: { rotate: 20 }
      },
      yAxis: { type: 'value', name: '毫秒(ms)' },
      series: [
        { name: '平均耗时(ms)', type: 'bar', barMaxWidth: 28, data: actions.map((a) => a.avgDurationMs ?? 0) },
        { name: '最大耗时(ms)', type: 'bar', barMaxWidth: 28, data: actions.map((a) => a.maxDurationMs ?? 0) }
      ]
    })
  } else if (actionChart) {
    actionChart.dispose()
    actionChart = null
  }
}

async function fetchDashboard() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const startTime = query.timeRange?.[0] ? new Date(query.timeRange[0]).toISOString() : undefined
    const endTime = query.timeRange?.[1] ? new Date(query.timeRange[1]).toISOString() : undefined
    const res = await getPerformanceDashboard({
      startTime,
      endTime,
      slowThresholdMs: query.slowThresholdMs
    })
    if (seq !== loadSeq) return
    dashboard.value = res
    await nextTick()
    renderCharts()
  } catch (err: unknown) {
    if (seq !== loadSeq) return
    dashboard.value = null
    const status = (err as { response?: { status?: number } })?.response?.status
    loadError.value = status === 403 ? '仅系统管理员可查看接口性能监控看板' : '性能监控数据加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

function resetFilters() {
  query.timeRange = []
  query.slowThresholdMs = 500
  fetchDashboard()
}

function handleResize() {
  trendChart?.resize()
  actionChart?.resize()
}

onMounted(() => {
  fetchDashboard()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  actionChart?.dispose()
})
</script>

<template>
  <div class="perf-dashboard">
    <el-card shadow="never" style="margin-bottom: 16px">
      <template #header>
        <div class="header-row">
          <span>接口性能监控看板</span>
          <el-tag type="warning" effect="plain">仅系统管理员可见 · 基于真实 AOP 审计耗时</el-tag>
        </div>
      </template>

      <div class="filters">
        <el-date-picker
          v-model="query.timeRange"
          type="datetimerange"
          value-format="YYYY-MM-DDTHH:mm:ss"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
        />
        <div class="threshold-box">
          <span>慢操作阈值(ms)</span>
          <el-input-number v-model="query.slowThresholdMs" :min="0" :step="100" controls-position="right" />
        </div>
        <el-button type="primary" :loading="loading" @click="fetchDashboard">查询分析</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>
    </el-card>

    <el-skeleton v-if="loading && !dashboard" :rows="5" animated />
    <el-alert v-else-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="fetchDashboard">重新加载</el-button>
      </template>
    </el-alert>

    <template v-else>
      <div class="kpi-grid">
        <el-card v-for="card in summaryCards" :key="card.label" shadow="hover">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-hint">{{ card.hint }}</div>
        </el-card>
      </div>

      <el-row :gutter="16" style="margin-top: 16px">
        <el-col :xs="24" :lg="12">
          <el-card shadow="never">
            <template #header>每日请求量与耗时趋势</template>
            <el-empty
              v-if="!dashboard || dashboard.dailyTrends.length === 0"
              description="暂无性能趋势样本"
              :image-size="64"
            />
            <div v-else ref="trendChartEl" class="chart-box" />
          </el-card>
        </el-col>
        <el-col :xs="24" :lg="12">
          <el-card shadow="never">
            <template #header>各业务动作耗时分布</template>
            <el-empty
              v-if="!dashboard || dashboard.actionStats.length === 0"
              description="暂无动作耗时统计"
              :image-size="64"
            />
            <div v-else ref="actionChartEl" class="chart-box" />
          </el-card>
        </el-col>
      </el-row>

      <el-card shadow="never" style="margin-top: 16px">
        <template #header>慢操作明细（Top 20）</template>
        <el-table :data="dashboard?.slowOperations ?? []" stripe empty-text="当前阈值下无慢操作记录">
          <el-table-column label="操作类型" width="170">
            <template #default="{ row }">{{ formatAuditAction(row.action) }}</template>
          </el-table-column>
          <el-table-column label="操作对象" width="160">
            <template #default="{ row }">{{ formatAuditTarget(row.targetType, row.targetId) }}</template>
          </el-table-column>
          <el-table-column label="结果" width="120">
            <template #default="{ row }">
              <el-tag :type="formatAuditOutcome(row.outcome).tagType" size="small">
                {{ formatAuditOutcome(row.outcome).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="耗时" width="110">
            <template #default="{ row }">
              <span class="slow-ms">{{ row.durationMs }} ms</span>
            </template>
          </el-table-column>
          <el-table-column prop="traceId" label="traceId" min-width="180" show-overflow-tooltip />
          <el-table-column label="发生时间" width="180">
            <template #default="{ row }">{{ formatShanghaiTime(row.occurredAt) }}</template>
          </el-table-column>
        </el-table>
      </el-card>
    </template>
  </div>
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
  align-items: center;
  gap: 12px;
}
.threshold-box {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #606266;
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
  height: 300px;
}
.slow-ms {
  color: #f56c6c;
  font-weight: 700;
}
</style>
