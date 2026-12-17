<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import * as echarts from 'echarts'
import { getPerformanceDashboard, type OperationLogItem, type PerformanceDashboard } from '@/api/audit'
import {
  formatAuditAction,
  formatAuditOutcome,
  formatAuditTarget,
  formatMetricRatio,
  formatShanghaiTime,
  shanghaiPickerTimeToUtc
} from '@/utils/m4Formatters'

const loading = ref(false)
const loadError = ref<string | null>(null)
const dashboard = ref<PerformanceDashboard | null>(null)
const drawerVisible = ref(false)
const activeOperation = ref<OperationLogItem | null>(null)
const route = useRoute()
let loadSeq = 0

const trendChartEl = ref<HTMLElement | null>(null)
const actionChartEl = ref<HTMLElement | null>(null)
let trendChart: echarts.ECharts | null = null
let actionChart: echarts.ECharts | null = null

const validTime = (value: unknown) => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/.test(value)
  && shanghaiPickerTimeToUtc(value) ? value : undefined
const start = validTime(route.query.start)
const end = validTime(route.query.end)
const threshold = typeof route.query.threshold === 'string' && /^\d+$/.test(route.query.threshold)
  ? Number(route.query.threshold)
  : 500
const query = reactive({
  timeRange: start && end ? [start, end] : [] as string[],
  slowThresholdMs: (Number.isSafeInteger(threshold) ? threshold : 500) as number | undefined
})

const summaryCards = computed(() => {
  const s = dashboard.value?.summary
  return [
    {
      label: '宸茶褰曟搷浣滄€绘暟',
      value: s ? String(s.totalCount) : '0',
      hint: `鎴愬姛 ${s?.successCount ?? 0} 路 澶辫触 ${s?.failedCount ?? 0} 路 鍥炴粴 ${s?.rolledBackCount ?? 0}`
    },
    {
      label: '澶辫触鍙婂洖婊氭搷浣滃崰姣?,
      value: formatMetricRatio(s?.failureRatePercent),
      hint: '澶辫触涓庡洖婊氭鏁板悎璁★紝鍗犲凡璁板綍鎿嶄綔鐨勬瘮渚?
    },
    {
      label: '骞冲潎鎿嶄綔鑰楁椂',
      value: s?.avgDurationMs != null ? `${s.avgDurationMs.toFixed(2)} ms` : '鏆傛棤鏁版嵁',
      hint: s?.maxDurationMs != null ? `鏈€澶ц€楁椂 ${s.maxDurationMs} ms` : '鏆傛棤鏈€澶ц€楁椂鏁版嵁'
    },
    {
      label: '鎱㈡搷浣滄鏁?,
      value: s ? String(s.slowCount) : '0',
      hint: `鑰楁椂杈惧埌 ${dashboard.value?.slowThresholdMs ?? query.slowThresholdMs ?? 500} 姣`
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
      legend: { data: ['宸茶褰曟搷浣滄暟', '骞冲潎鑰楁椂锛堟绉掞級', '鎱㈡搷浣滄暟'] },
      xAxis: { type: 'category', data: trends.map((t) => t.timeBucket) },
      yAxis: [
        { type: 'value', name: '娆℃暟', minInterval: 1 },
        { type: 'value', name: '鑰楁椂锛堟绉掞級' }
      ],
      series: [
        { name: '宸茶褰曟搷浣滄暟', type: 'bar', barMaxWidth: 32, data: trends.map((t) => t.totalCount) },
        {
          name: '骞冲潎鑰楁椂锛堟绉掞級',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          data: trends.map((t) => t.avgDurationMs ?? '-')
        },
        { name: '鎱㈡搷浣滄暟', type: 'bar', barMaxWidth: 24, data: trends.map((t) => t.slowCount) }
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
      legend: { data: ['骞冲潎鑰楁椂(ms)', '鏈€澶ц€楁椂(ms)'] },
      xAxis: {
        type: 'category',
        data: actions.map((a) => formatAuditAction(a.action)),
        axisLabel: { rotate: 20 }
      },
      yAxis: { type: 'value', name: '姣(ms)' },
      series: [
        { name: '骞冲潎鑰楁椂(ms)', type: 'bar', barMaxWidth: 28, data: actions.map((a) => a.avgDurationMs ?? 0) },
        { name: '鏈€澶ц€楁椂(ms)', type: 'bar', barMaxWidth: 28, data: actions.map((a) => a.maxDurationMs ?? 0) }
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
    const startTime = shanghaiPickerTimeToUtc(query.timeRange?.[0])
    const endTime = shanghaiPickerTimeToUtc(query.timeRange?.[1])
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
    loadError.value = status === 403 ? '浠呯郴缁熺鐞嗗憳鍙煡鐪嬫帴鍙ｆ€ц兘鐩戞帶鐪嬫澘' : '鎬ц兘鐩戞帶鏁版嵁鍔犺浇澶辫触锛岃閲嶈瘯'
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

function showOperation(operation: OperationLogItem) {
  activeOperation.value = operation
  drawerVisible.value = true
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
        <span>鎺ュ彛鎬ц兘鐩戞帶</span>
      </template>

<p class="coverage-note page-helper-text">
  根据已记录的系统操作统计，统计范围限于纳入操作日志的业务，时间均为北京时间。
</p>

      <div class="filters">
        <el-date-picker
          v-model="query.timeRange"
          type="datetimerange"
          value-format="YYYY-MM-DDTHH:mm:ss"
          range-separator="鑷?
          start-placeholder="寮€濮嬫椂闂?
          end-placeholder="缁撴潫鏃堕棿"
        />
        <div class="threshold-box">
          <span>鎱㈡搷浣滈槇鍊硷紙姣锛?/span>
          <el-input-number v-model="query.slowThresholdMs" aria-label="鎱㈡搷浣滈槇鍊硷紙姣锛? :min="0" :precision="0" :step="100" controls-position="right" />
        </div>
        <el-button type="primary" :loading="loading" @click="fetchDashboard">鏌ヨ鍒嗘瀽</el-button>
        <el-button @click="resetFilters">閲嶇疆</el-button>
      </div>
    </el-card>

    <el-skeleton v-if="loading && !dashboard" :rows="5" animated />
    <el-alert v-else-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="fetchDashboard">閲嶆柊鍔犺浇</el-button>
      </template>
    </el-alert>

    <template v-else>
      <div class="kpi-grid">
        <el-card v-for="card in summaryCards" :key="card.label" shadow="hover">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-hint page-helper-text">{{ card.hint }}</div>
        </el-card>
      </div>

      <el-row :gutter="16" style="margin-top: 16px">
        <el-col :xs="24" :lg="12">
          <el-card shadow="never">
            <template #header>姣忔棩鎿嶄綔閲忎笌鑰楁椂瓒嬪娍</template>
            <el-empty
              v-if="!dashboard || dashboard.dailyTrends.length === 0"
              description="鎵€閫夋椂娈靛唴鏆傛棤宸茶褰曠殑鎿嶄綔"
              :image-size="64"
            />
            <div v-else ref="trendChartEl" class="chart-box" />
          </el-card>
        </el-col>
        <el-col :xs="24" :lg="12">
          <el-card shadow="never">
            <template #header>鍚勪笟鍔″姩浣滆€楁椂鍒嗗竷</template>
            <el-empty
              v-if="!dashboard || dashboard.actionStats.length === 0"
              description="鏆傛棤鍔ㄤ綔鑰楁椂缁熻"
              :image-size="64"
            />
            <div v-else ref="actionChartEl" class="chart-box" />
          </el-card>
        </el-col>
      </el-row>

      <el-card shadow="never" style="margin-top: 16px">
        <template #header>鑰楁椂杈冮暱鐨勬搷浣滐紙鏈€澶?20 鏉★級</template>
        <el-table :data="dashboard?.slowOperations ?? []" stripe empty-text="褰撳墠闃堝€间笅鏃犳參鎿嶄綔璁板綍">
          <el-table-column label="鎿嶄綔绫诲瀷" width="170">
            <template #default="{ row }">{{ formatAuditAction(row.action) }}</template>
          </el-table-column>
          <el-table-column label="鎿嶄綔瀵硅薄" width="160">
            <template #default="{ row }">{{ formatAuditTarget(row.targetType, row.targetId, row.targetName) }}</template>
          </el-table-column>
          <el-table-column label="缁撴灉" width="120">
            <template #default="{ row }">
              <el-tag :type="formatAuditOutcome(row.outcome).tagType" size="small">
                {{ formatAuditOutcome(row.outcome).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="鑰楁椂" width="110">
            <template #default="{ row }">
              <span class="slow-ms">{{ row.durationMs }} ms</span>
            </template>
          </el-table-column>
          <el-table-column label="鍙戠敓鏃堕棿" width="180">
            <template #default="{ row }">{{ formatShanghaiTime(row.occurredAt) }}</template>
          </el-table-column>
          <el-table-column label="璇︽儏" min-width="100">
            <template #default="{ row }">
              <el-button type="primary" link @click="showOperation(row)">鎺掓煡璇︽儏</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </template>
    <el-drawer v-model="drawerVisible" title="鎿嶄綔鎺掓煡璇︽儏" size="460px">
      <el-descriptions v-if="activeOperation" :column="1" border>
        <el-descriptions-item label="鎿嶄綔绫诲瀷">{{ formatAuditAction(activeOperation.action) }}</el-descriptions-item>
        <el-descriptions-item label="璇锋眰杩借釜缂栧彿">{{ activeOperation.traceId || '鏈褰? }}</el-descriptions-item>
        <el-descriptions-item label="鍘熷鎿嶄綔缂栫爜">{{ activeOperation.action }}</el-descriptions-item>
        <el-descriptions-item v-if="activeOperation.errorType" label="寮傚父绫诲瀷">{{ activeOperation.errorType }}</el-descriptions-item>
      </el-descriptions>
      <router-link
        v-if="activeOperation?.traceId"
        class="log-link"
        :to="{ name: 'operation-logs', query: { traceId: activeOperation.traceId, from: 'performance', start: query.timeRange?.[0], end: query.timeRange?.[1], threshold: query.slowThresholdMs } }"
      >鏌ョ湅鍚屼竴璇锋眰鐨勬搷浣滄棩蹇?/router-link>
    </el-drawer>
  </div>
</template>

<style scoped>
.log-link {
  display: inline-block;
  margin-top: 14px;
  color: var(--el-color-primary);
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
.chart-box {
  width: 100%;
  height: 300px;
}
.slow-ms {
  color: #f56c6c;
  font-weight: 700;
}
</style>
