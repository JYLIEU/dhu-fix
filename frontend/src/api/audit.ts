import { request } from './http'
import type { PageResult } from './notification'

export interface OperationLogItem {
  id: number
  actorUserId: number | null
  action: string
  targetType: string
  targetId: string | null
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

export async function listOperationLogs(
  params: OperationLogQueryParams = {}
): Promise<PageResult<OperationLogItem>> {
  if (USE_MOCK) {
    return {
      records: [
        {
          id: 1,
          actorUserId: 2001,
          action: 'ORDER_INSPECTION',
          targetType: 'REPAIR_ORDER',
          targetId: '1024',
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
    params
  })
}
