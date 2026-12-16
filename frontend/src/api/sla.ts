import { request } from './http'
import { M4_ERROR_MESSAGES } from './m4Errors'
import type { PageResult } from './notification'

export interface SlaRuleItem {
  id: number
  priority: 'URGENT' | 'HIGH' | 'NORMAL'
  version: number
  acceptMinutes: number
  repairMinutes: number
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface SlaRuleUpdatePayload {
  priority: 'URGENT' | 'HIGH' | 'NORMAL'
  acceptMinutes: number
  repairMinutes: number
}

export interface SlaEventItem {
  id: number
  orderId: number
  orderNo: string | null
  orderTitle: string | null
  repairRound: number
  eventKey: string
  phaseVersion: number
  eventType: string
  status: string
  retryCount: number
  nextRetryAt: string | null
  lastError: string | null
  deadline: string
  detectedAt: string
  updatedAt: string
}

export interface SlaEventQueryParams {
  orderId?: number
  keyword?: string
  eventType?: string
  status?: string
  campusId?: number
  page?: number
  size?: number
}

export interface SlaEventPage extends PageResult<SlaEventItem> {
  schedulingEnabled: boolean
  localAcceptanceEnabled?: boolean
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export async function listSlaRules(
  params: { priority?: string; enabledOnly?: boolean } = {}
): Promise<SlaRuleItem[]> {
  if (USE_MOCK) {
    return [
      {
        id: 1,
        priority: 'URGENT',
        version: 1,
        acceptMinutes: 15,
        repairMinutes: 120,
        enabled: true,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z'
      },
      {
        id: 2,
        priority: 'HIGH',
        version: 1,
        acceptMinutes: 60,
        repairMinutes: 480,
        enabled: true,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z'
      },
      {
        id: 3,
        priority: 'NORMAL',
        version: 1,
        acceptMinutes: 240,
        repairMinutes: 2880,
        enabled: true,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z'
      }
    ]
  }
  return request<SlaRuleItem[]>({
    url: '/admin/sla-rules',
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES,
    params
  })
}

export async function publishSlaRule(payload: SlaRuleUpdatePayload): Promise<SlaRuleItem> {
  if (USE_MOCK) {
    return {
      id: Date.now(),
      priority: payload.priority,
      version: 2,
      acceptMinutes: payload.acceptMinutes,
      repairMinutes: payload.repairMinutes,
      enabled: true,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    }
  }
  return request<SlaRuleItem>({
    url: '/admin/sla-rules',
    method: 'PUT',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 409: '服务时限标准已更新，请刷新后再试' },
    data: payload
  })
}

export async function listSlaEvents(
  params: SlaEventQueryParams = {}
): Promise<SlaEventPage> {
  if (USE_MOCK) {
    const example = {
      id: 1,
      orderId: 202,
      orderNo: 'WX-202',
      orderTitle: '教学楼照明故障',
      repairRound: 3,
      eventKey: '202:3:7:ACCEPT_TIMEOUT',
      phaseVersion: 7,
      eventType: 'ACCEPT_TIMEOUT',
      status: 'ESCALATED',
      retryCount: 0,
      nextRetryAt: null,
      lastError: null,
      deadline: '2026-12-10T07:45:00Z',
      detectedAt: '2026-12-10T08:00:00Z',
      updatedAt: '2026-12-10T08:00:01Z'
    } satisfies SlaEventItem
    const keyword = params.keyword?.trim().toLowerCase() ?? ''
    const matches = (params.orderId == null || example.orderId === params.orderId)
      && (params.eventType == null || example.eventType === params.eventType)
      && (params.status == null || example.status === params.status)
      && (params.campusId == null || params.campusId === 1)
      && (example.orderNo.toLowerCase().includes(keyword) || example.orderTitle.toLowerCase().includes(keyword))
    return {
      records: matches && (params.page ?? 1) === 1 ? [example] : [],
      total: matches ? 1 : 0,
      page: params.page ?? 1,
      size: params.size ?? 20,
      schedulingEnabled: false
    }
  }
  return request<SlaEventPage>({
    url: '/admin/sla-events',
    method: 'GET',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 403: '您无权查看所选校区的超时预警' },
    params
  })
}

export interface SlaLocalPreview {
  orderId: number
  orderNo: string
  status: string
  workerId: number | null
  repairRound: number
  version: number
  deadline: string | null
  eligible: boolean
  eventType: string | null
  action: string
  event: SlaEventItem | null
  consecutiveTimeoutReassigns?: number
}

export function previewLocalSla(orderId: number, orderNo: string) {
  return request<SlaLocalPreview>({
    url: `/admin/sla-local-acceptance/${orderId}`,
    method: 'GET',
    params: { orderNo }
  })
}

export function executeLocalSla(preview: SlaLocalPreview) {
  const { orderId, orderNo, status, repairRound, version, deadline } = preview
  return request<SlaEventItem>({
    url: `/admin/sla-local-acceptance/${orderId}/execute`,
    method: 'POST',
    data: { orderNo, status, repairRound, version, deadline }
  })
}

export function compensateLocalNotifications(orderId: number, orderNo: string) {
  return request<{ checkedFlows: number; failedFlowIds: number[] }>({
    url: `/admin/sla-local-acceptance/${orderId}/compensate`,
    method: 'POST',
    data: { orderNo }
  })
}
