import { request } from './http'
import { M4_ERROR_MESSAGES } from './m4Errors'
import type { PageResult } from './notification'

export interface OperationLogItem {
  id: number
  actorUserId: number | null
  actorName?: string | null
  action: string
  targetType: string
  targetId: string | null
  targetName?: string | null
  outcome: 'SUCCESS' | 'FAILED' | 'ROLLED_BACK' | string
  durationMs: number
  traceId: string
  errorType: string | null
  summary: string | null
  occurredAt: string
}

export interface OperationLogQueryParams {
  actorUserId?: number
  action?: string
  outcome?: string
  traceId?: string
  startTime?: string
  endTime?: string
  page?: number
  size?: number
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export interface PerformanceSummary {
  totalCount: number
  successCount: number
  failedCount: number
  rolledBackCount: number
  failureRatePercent: number | null
  avgDurationMs: number | null
  maxDurationMs: number | null
  slowCount: number
}

export interface ActionPerformanceStat {
  action: string
  totalCount: number
  successCount: number
  failedOrRolledBackCount: number
  failureRatePercent: number | null
  avgDurationMs: number | null
  maxDurationMs: number | null
  slowCount: number
}

export interface PerformanceTrendPoint {
  timeBucket: string
  totalCount: number
  failedOrRolledBackCount: number
  avgDurationMs: number | null
  slowCount: number
}

export interface PerformanceDashboard {
  slowThresholdMs: number
  summary: PerformanceSummary
  actionStats: ActionPerformanceStat[]
  dailyTrends: PerformanceTrendPoint[]
  slowOperations: OperationLogItem[]
}

export interface PerformanceQueryParams {
  startTime?: string
  endTime?: string
  slowThresholdMs?: number
}

export async function listOperationLogs(
  params: OperationLogQueryParams = {}
): Promise<PageResult<OperationLogItem>> {
  if (USE_MOCK) {
    return {
      records: [
        {
          id: 1,
          actorUserId: 2001,
          actorName: '报修用户',
          action: 'ORDER_INSPECTION',
          targetType: 'REPAIR_ORDER',
          targetId: '1024',
          targetName: 'WX20261210001024',
          outcome: 'SUCCESS',
          durationMs: 42,
          traceId: '4f8d92c1e6a34b21',
          errorType: null,
          summary: '[expectedVersion=3, passed=true, hasReason=false]',
          occurredAt: '2026-12-10T08:00:00Z'
        }
      ],
      total: 1,
      page: params.page ?? 1,
      size: params.size ?? 20
    }
  }
  return request<PageResult<OperationLogItem>>({
    url: '/admin/operation-logs',
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES,
    params
  })
}

export async function getPerformanceDashboard(
  params: PerformanceQueryParams = {}
): Promise<PerformanceDashboard> {
  if (USE_MOCK) {
    return {
      slowThresholdMs: params.slowThresholdMs ?? 500,
      summary: {
        totalCount: 12,
        successCount: 11,
        failedCount: 0,
        rolledBackCount: 1,
        failureRatePercent: 8.33,
        avgDurationMs: 48.5,
        maxDurationMs: 620,
        slowCount: 1
      },
      actionStats: [
        {
          action: 'ORDER_INSPECTION',
          totalCount: 5,
          successCount: 4,
          failedOrRolledBackCount: 1,
          failureRatePercent: 20.0,
          avgDurationMs: 64.0,
          maxDurationMs: 620,
          slowCount: 1
        }
      ],
      dailyTrends: [
        {
          timeBucket: '2026-12-10',
          totalCount: 12,
          failedOrRolledBackCount: 1,
          avgDurationMs: 48.5,
          slowCount: 1
        }
      ],
      slowOperations: []
    }
  }
  return request<PerformanceDashboard>({
    url: '/admin/operation-logs/performance',
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES,
    params
  })
}
