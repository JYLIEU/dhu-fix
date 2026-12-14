import { request } from './http'
import { M4_ERROR_MESSAGES } from './m4Errors'

const statisticsErrors = { ...M4_ERROR_MESSAGES, 403: '您无权查看所选校区的统计数据' }

export interface FaultCategoryStat {
  categoryId: number
  categoryName: string
  orderCount: number
  ratioPercent: number | null
}

export interface OrderStatusStat {
  status: string
  orderCount: number
  ratioPercent: number | null
}

export interface OverviewStatistics {
  totalOrders: number
  completedOrders: number
  validOrders: number
  completionRate: number | null
  autoDispatchSuccessRate: number | null
  avgAcceptMinutes: number | null
  avgRepairMinutes: number | null
  slaComplianceRate: number | null
  slaEvaluatedPhaseCount?: number
  slaFinishedPhaseCount?: number
  reworkRate: number | null
  avgSatisfactionStar: number | null
  evaluationCount: number
  totalMaterialCost: number
  faultCategoryDistribution: FaultCategoryStat[]
  pendingOrders?: number
  processingOrders?: number
  toAcceptOrders?: number
  reworkOrders?: number
  cancelledOrders?: number
  rejectedOrders?: number
  statusDistribution?: OrderStatusStat[]
}

export interface TrendPoint {
  timeBucket: string
  totalCount: number
  validCount?: number
  completedCount: number
  completionRate: number | null
}

export interface WorkerEfficiency {
  workerId: number
  workerUserId: number
  finishedRoundCount: number
  avgAcceptMinutes: number | null
  avgRepairMinutes: number | null
  reworkRate: number | null
  avgSatisfactionStar: number | null
  evaluationCount: number
  workerDisplayName?: string | null
}

export interface MaterialCostStat {
  materialId: number
  sku: string
  materialName: string
  unit: string
  netQuantity: number
  netCost: number
}

export interface StatisticsQueryParams {
  startDate?: string
  endDate?: string
  campusId?: number
  categoryId?: number
  granularity?: 'DAY' | 'WEEK' | 'MONTH'
}

export interface CampusOption {
  id: number
  name: string
}

export function getCampusOptions(): Promise<CampusOption[]> {
  return request<CampusOption[]>({
    url: '/statistics/campus-options',
    method: 'GET',
    errorMessageByStatus: {
      ...M4_ERROR_MESSAGES,
      403: '您无权查询校区选项',
      404: '校区选项暂不可用，请稍后重试',
      500: '校区选项加载失败，请稍后重试'
    }
  })
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export async function getOverviewStatistics(
  params: StatisticsQueryParams = {}
): Promise<OverviewStatistics> {
  if (USE_MOCK) {
    return {
      totalOrders: 8,
      completedOrders: 4,
      validOrders: 6,
      completionRate: 66.67,
      autoDispatchSuccessRate: 83.33,
      avgAcceptMinutes: 34.17,
      avgRepairMinutes: 152.0,
      slaComplianceRate: 81.82,
      slaEvaluatedPhaseCount: 11,
      slaFinishedPhaseCount: 11,
      reworkRate: 25.0,
      avgSatisfactionStar: 4.0,
      evaluationCount: 3,
      totalMaterialCost: 175.0,
      faultCategoryDistribution: [
        { categoryId: 1, categoryName: '水电', orderCount: 4, ratioPercent: 50.0 },
        { categoryId: 2, categoryName: '空调', orderCount: 3, ratioPercent: 37.5 },
        { categoryId: 3, categoryName: '网络', orderCount: 1, ratioPercent: 12.5 }
      ],
      pendingOrders: 1,
      processingOrders: 1,
      toAcceptOrders: 0,
      reworkOrders: 0,
      cancelledOrders: 1,
      rejectedOrders: 1,
      statusDistribution: [
        { status: 'COMPLETED', orderCount: 4, ratioPercent: 50.0 },
        { status: 'PROCESSING', orderCount: 1, ratioPercent: 12.5 },
        { status: 'TO_ASSIGN', orderCount: 1, ratioPercent: 12.5 },
        { status: 'CANCELLED', orderCount: 1, ratioPercent: 12.5 },
        { status: 'REJECTED', orderCount: 1, ratioPercent: 12.5 }
      ]
    }
  }
  return request<OverviewStatistics>({
    url: '/statistics/overview',
    method: 'GET',
    errorMessageByStatus: statisticsErrors,
    params
  })
}

export async function getStatisticsTrends(
  params: StatisticsQueryParams = {}
): Promise<TrendPoint[]> {
  if (USE_MOCK) {
    return [
      { timeBucket: '2026-12-01', totalCount: 2, validCount: 2, completedCount: 2, completionRate: 100.0 },
      { timeBucket: '2026-12-02', totalCount: 3, validCount: 3, completedCount: 1, completionRate: 33.33 },
      { timeBucket: '2026-12-03', totalCount: 3, validCount: 3, completedCount: 1, completionRate: 33.33 }
    ]
  }
  return request<TrendPoint[]>({
    url: '/statistics/trends',
    method: 'GET',
    errorMessageByStatus: statisticsErrors,
    params
  })
}

export async function getWorkerEfficiency(
  params: StatisticsQueryParams = {}
): Promise<WorkerEfficiency[]> {
  if (USE_MOCK) {
    return [
      {
        workerId: 101,
        workerUserId: 3001,
        finishedRoundCount: 4,
        avgAcceptMinutes: 21.25,
        avgRepairMinutes: 165.0,
        reworkRate: 33.33,
        avgSatisfactionStar: 4.0,
        evaluationCount: 3
      }
    ]
  }
  return request<WorkerEfficiency[]>({
    url: '/statistics/workers',
    method: 'GET',
    errorMessageByStatus: statisticsErrors,
    params
  })
}

export async function getMaterialCostStats(
  params: StatisticsQueryParams = {}
): Promise<MaterialCostStat[]> {
  if (USE_MOCK) {
    return [
      { materialId: 1, sku: 'SKU-1', materialName: '阀门', unit: '个', netQuantity: 2, netCost: 100.0 },
      { materialId: 2, sku: 'SKU-2', materialName: '水管', unit: '米', netQuantity: 3, netCost: 75.0 }
    ]
  }
  return request<MaterialCostStat[]>({
    url: '/statistics/materials',
    method: 'GET',
    errorMessageByStatus: statisticsErrors,
    params
  })
}

export async function downloadOverviewCsv(params: StatisticsQueryParams = {}): Promise<Blob> {
  if (USE_MOCK) {
    return new Blob(['\uFEFF指标名称,指标值\n报修总量,8\n'], { type: 'text/csv;charset=utf-8;' })
  }
  return request<Blob>({
    url: '/statistics/export',
    method: 'GET',
    errorMessageByStatus: statisticsErrors,
    params,
    responseType: 'blob'
  })
}
