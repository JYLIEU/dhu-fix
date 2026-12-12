<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { getWorkerEfficiency, type WorkerEfficiency } from '@/api/analytics'
import { formatMetricRatio, formatMinutes, getDefaultShanghaiDateRange } from '@/utils/m4Formatters'

const loading = ref(false)
const loadError = ref<string | null>(null)
const rows = ref<WorkerEfficiency[]>([])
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
    legend: { data: ['平均接单耗时（分钟）', '平均维修耗时（分钟）'] },
    xAxis: { type: 'category', data: rows.value.map((r) => `维修人员 #${r.workerId}`) },
    yAxis: { type: 'value', name: '分钟' },
    series: [
      { name: '平均接单耗时（分钟）', type: 'bar', data: rows.value.map((r) => r.avgAcceptMinutes ?? 0) },
      { name: '平均维修耗时（分钟）', type: 'bar', data: rows.value.map((r) => r.avgRepairMinutes ?? 0) }
    ]
  })
}

async function loadData() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = null
  try {
    const res = await getWorkerEfficiency({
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
    loadError.value = '维修人员效率数据加载失败，请重试'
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
        <span>维修人员效率排行</span>
        <el-tag type="info" effect="plain">供后勤管理员评估接单速度与维修质量</el-tag>
      </div>
    </template>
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
      <el-button type="primary" :loading="loading" @click="loadData">查询</el-button>
    </div>

    <div class="directory-hint">提示：联调人员目录后将自动显示维修人员姓名，当前暂以档案编号标识。</div>

    <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" style="margin-bottom: 16px">
      <template #default>
        <el-button type="primary" link @click="loadData">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="!loading && rows.length === 0" description="暂无维修人员效率数据" />
    <template v-else>
      <div ref="chartEl" style="width: 100%; height: 280px; margin-bottom: 16px" />
      <el-table :data="rows" stripe>
        <el-table-column label="维修人员" width="140">
          <template #default="{ row }">维修人员 #{{ row.workerId }}</template>
        </el-table-column>
        <el-table-column prop="finishedRoundCount" label="累计完工次数" width="120" />
        <el-table-column label="平均接单耗时" width="140">
          <template #default="{ row }">{{ formatMinutes(row.avgAcceptMinutes) }}</template>
        </el-table-column>
        <el-table-column label="平均维修耗时" width="140">
          <template #default="{ row }">{{ formatMinutes(row.avgRepairMinutes) }}</template>
        </el-table-column>
        <el-table-column label="返修率" width="110">
          <template #default="{ row }">{{ formatMetricRatio(row.reworkRate) }}</template>
        </el-table-column>
        <el-table-column label="服务满意度" min-width="170">
          <template #default="{ row }">
            {{
              row.avgSatisfactionStar != null
                ? `${row.avgSatisfactionStar.toFixed(2)} 分（${row.evaluationCount} 条评价）`
                : '暂无评价'
            }}
          </template>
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
  margin-bottom: 12px;
}
.directory-hint {
  margin-bottom: 14px;
  font-size: 12px;
  color: #909399;
}
</style>
