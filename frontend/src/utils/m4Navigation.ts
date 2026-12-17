import type { LocationQuery, LocationQueryRaw, Router } from 'vue-router'
import { checkNotificationOrderAccess, type NotificationItem } from '@/api/notification'
import { safeRedirect } from '@/router/authGuard'
import { getMyTask } from '@/api/maintenance'

const QUALITY_ORIGINS = [
  'notification-center', 'sla-events', 'm2-orders', 'm2-order-detail', 'maintenance-tasks', 'repair-workspace'
]
const BUSINESS_ROUTES = ['quality-workbench', ...QUALITY_ORIGINS]

export function positiveQueryInteger(value: unknown): number | undefined {
  if (typeof value !== 'string' || !/^\d+$/.test(value)) return undefined
  const parsed = Number(value)
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : undefined
}

export function businessReturnPath(
  router: Router, value: unknown, roles: string[], routeNames: string[], from?: string
) {
  const path = safeRedirect(router, value, roles)
  if (!path) return undefined
  const target = router.resolve(path)
  if (typeof target.name !== 'string' || !routeNames.includes(target.name)) return undefined

  const visited = new Set(from ? [from] : [])
  let current = target
  while (true) {
    const name = current.name
    if (typeof name !== 'string' || !BUSINESS_ROUTES.includes(name) || visited.has(name)) return undefined
    if (name === 'repair-workspace' && !roles.includes('WORKER')) return undefined
    visited.add(name)
    if (current.query.returnTo === undefined) return path
    const next = safeRedirect(router, current.query.returnTo, roles)
    if (!next) return undefined
    current = router.resolve(next)
  }
}

export function m2QualitySource(routeName: unknown) {
  if (routeName === 'm2-orders') return 'm2-order-list'
  if (routeName === 'm2-order-detail') return 'm2-order-detail'
  return undefined
}

export function qualityReturnPath(router: Router, query: Partial<LocationQuery>, roles: string[]) {
  const path = businessReturnPath(router, query.returnTo, roles, QUALITY_ORIGINS, 'quality-workbench')
  if (!path) return undefined
  const target = router.resolve(path)
  const source = m2QualitySource(target.name)
  if (query.source !== undefined && (!source || query.source !== source)) return undefined
  if (target.name === 'm2-order-detail' || target.name === 'repair-workspace') {
    const orderId = positiveQueryInteger(query.orderId)
    if (!orderId || orderId !== positiveQueryInteger(target.params.orderId)) return undefined
  }
  return path
}

export function qualityOrderDetailLocation(
  router: Router, orderId: number, repairRound: number, workbenchQuery: LocationQueryRaw
) {
  const returnTo = router.resolve({
    name: 'quality-workbench',
    query: { ...workbenchQuery, detailOrderId: orderId }
  }).fullPath
  return { name: 'm2-order-detail', params: { orderId }, query: { repairRound, returnTo } }
}

export function m2DetailReturnPath(
  router: Router, query: Partial<LocationQuery>, roles: string[], orderId: number | undefined
) {
  const path = safeRedirect(router, query.returnTo, roles)
  if (!path) return undefined
  const target = router.resolve(path)
  if (target.name !== 'quality-workbench' || orderId === undefined) return undefined
  const { detailOrderId, ...workbenchQuery } = target.query
  if (positiveQueryInteger(detailOrderId === undefined ? workbenchQuery.orderId : detailOrderId) !== orderId) {
    return undefined
  }
  if (workbenchQuery.orderId !== undefined && !positiveQueryInteger(workbenchQuery.orderId)) return undefined
  if (target.query.returnTo !== undefined && !qualityReturnPath(router, target.query, roles)) return undefined
  return detailOrderId === undefined
    ? path
    : router.resolve({ path: target.path, query: workbenchQuery, hash: target.hash }).fullPath
}

export interface NotificationRouteTarget {
  name: 'm2-order-detail' | 'repair-workspace' | 'sla-events' | 'quality-workbench' | 'notification-center'
  params?: { orderId: number }
  query?: {
    orderId?: number
    repairRound?: number
    eventType?: string
    eventKey?: string
    returnTo?: string
  }
}

export interface NotificationBusinessAction {
  label: string
  location: NotificationRouteTarget
}

const SLA_EVENT_PATTERN =
  /^(?:sla:(?:reassigned|remind|escalate|no_candidate|failed):)?(\d+):(\d+):(?:\d+|v\d+:w\d+):(?:ACCEPT_TIMEOUT|REPAIR_TIMEOUT|TO_ASSIGN_REMIND|TO_ACCEPT_REMIND)$/

export function isHistoricalReleaseNotification(item: Pick<NotificationItem, 'orderId' | 'eventKey'>): boolean {
  if (!item.orderId) return false
  return new RegExp(`^order:${item.orderId}:v\\d+:(REQUEUE_TIMEOUT|TRANSFER)$`).test(item.eventKey)
}

export function extractNotificationRepairRound(item: NotificationItem): number | undefined {
  if (!item.orderId) return undefined
  const event = SLA_EVENT_PATTERN.exec(item.eventKey)
  let round = event && Number(event[1]) === item.orderId ? positiveQueryInteger(event[2]) : undefined
  const acceptance = /^order:(\d+):v\d+:(ACCEPT_RESULT|REQUEST_REWORK)$/.exec(item.eventKey)
  if (item.type === 'ORDER_PROGRESS' && acceptance && Number(acceptance[1]) === item.orderId) {
    // 验收通知的事件键保存工单版本，轮次在服务生成的消息标题中。
    const message = /^工单\s*#(\d+)\s*第\s*(\d+)\s*轮(维修已验收通过|验收未通过)/.exec(item.content)
    const resultLabel = acceptance[2] === 'ACCEPT_RESULT' ? '维修已验收通过' : '验收未通过'
    if (message && Number(message[1]) === item.orderId && message[3] === resultLabel) {
      round = positiveQueryInteger(message[2])
    }
  }
  return round
}

/**
 * “查看相关工单”统一进入 M2 工单详情页，使用真实内部工单 ID 并携带 returnTo。
 */
export function notificationOrderDetailLocation(item: NotificationItem, returnTo: string): NotificationRouteTarget {
  if (!item.orderId) return { name: 'notification-center' }
  return {
    name: 'm2-order-detail',
    params: { orderId: item.orderId },
    query: {
      repairRound: extractNotificationRepairRound(item),
      returnTo
    }
  }
}

/**
 * 区分角色专属的“前往业务处理”入口，与“查看相关工单”（M2 详情）语义分离。
 */
export function notificationBusinessAction(
  item: NotificationItem,
  returnTo: string,
  roles: string[] = [],
  overrides?: { orderAccessible?: boolean; workerTaskAccessible?: boolean }
): NotificationBusinessAction | null {
  if (!item.orderId) return null
  const orderAccessible = overrides?.orderAccessible ?? item.orderAccessible
  if (orderAccessible === false || isHistoricalReleaseNotification(item)) {
    return null
  }

  const round = extractNotificationRepairRound(item)
  const event = SLA_EVENT_PATTERN.exec(item.eventKey)
  const slaType = Number(event?.[1]) === item.orderId ? item.eventKey.split(':').at(-1) : undefined
  const orderAction = /^order:(\d+):v\d+:([A-Z_]+)$/.exec(item.eventKey)
  const action = Number(orderAction?.[1]) === item.orderId ? orderAction?.[2] : undefined
  const isAdmin = roles.some((role) => role === 'SYS_ADMIN' || role === 'LOGISTICS_ADMIN')
  const isWorkerOnly = roles.includes('WORKER') && !isAdmin

  if (isWorkerOnly) {
    const workerTaskAccessible = overrides?.workerTaskAccessible ?? item.workerTaskAccessible
    if (workerTaskAccessible === false) return null
    if (
      item.type === 'URGE'
      || slaType === 'REPAIR_TIMEOUT'
      || item.eventKey.startsWith('sla:reassigned:')
      || ['ASSIGN', 'CLAIM', 'REQUEST_REWORK'].includes(action ?? '')
    ) {
      return {
        label: '前往维修任务',
        location: {
          name: 'repair-workspace',
          params: { orderId: item.orderId },
          query: { repairRound: round, returnTo }
        }
      }
    }
    return null
  }

  if (isAdmin) {
    if (slaType && !item.eventKey.startsWith('sla:reassigned:')) {
      return {
        label: '前往超时预警',
        location: {
          name: 'sla-events',
          query: {
            orderId: item.orderId,
            eventType: slaType,
            eventKey: /^sla:[a-z_]+:(.+)$/.exec(item.eventKey)?.[1],
            returnTo
          }
        }
      }
    }
    if (
      ['ACCEPT_RESULT', 'REQUEST_REWORK', 'COMPLETE_REPAIR', 'REQUEUE_REWORK'].includes(action ?? '')
      || ['TO_ACCEPT', 'REWORK', 'COMPLETED'].includes(item.orderStatus ?? '')
    ) {
      return {
        label: '前往验收与评价',
        location: {
          name: 'quality-workbench',
          query: { orderId: item.orderId, repairRound: round, returnTo }
        }
      }
    }
    return null
  }

  if (roles.includes('REPORTER')) {
    if (item.orderStatus === 'TO_ACCEPT' || (!item.orderStatus && (action === 'COMPLETE_REPAIR' || slaType === 'TO_ACCEPT_REMIND'))) {
      return {
        label: '前往验收',
        location: {
          name: 'quality-workbench',
          query: { orderId: item.orderId, repairRound: round, returnTo }
        }
      }
    }
    if (item.orderStatus === 'COMPLETED' || (!item.orderStatus && action === 'ACCEPT_RESULT')) {
      return {
        label: '前往评价',
        location: {
          name: 'quality-workbench',
          query: { orderId: item.orderId, repairRound: round, returnTo }
        }
      }
    }
    if (item.orderStatus === 'REWORK' || action === 'REQUEST_REWORK') {
      return {
        label: '前往验收与评价',
        location: {
          name: 'quality-workbench',
          query: { orderId: item.orderId, repairRound: round, returnTo }
        }
      }
    }
  }

  return null
}

export interface NotificationAccessResolution {
  orderAccessible: boolean
  businessAction: NotificationBusinessAction | null
  orderLocation: NotificationRouteTarget
}

export async function resolveNotificationAccess(
  item: NotificationItem,
  returnTo: string,
  roles: string[] = []
): Promise<NotificationAccessResolution> {
  const orderLocation = notificationOrderDetailLocation(item, returnTo)
  if (!item.orderId) {
    return { orderAccessible: false, businessAction: null, orderLocation }
  }
  let orderAccessible = item.orderAccessible
  if (orderAccessible === null || orderAccessible === undefined) {
    try {
      await checkNotificationOrderAccess(item.orderId)
      orderAccessible = true
    } catch (error) {
      const status = (error as { response?: { status?: number } } | null)?.response?.status
      if (status !== 403 && status !== 404) throw error
      orderAccessible = false
    }
  }

  if (!orderAccessible) {
    return { orderAccessible: false, businessAction: null, orderLocation }
  }

  let workerTaskAccessible = item.workerTaskAccessible
  const candidateAction = notificationBusinessAction(item, returnTo, roles, {
    orderAccessible: true,
    workerTaskAccessible: workerTaskAccessible ?? undefined
  })
  if (
    candidateAction?.location.name === 'repair-workspace'
    && (workerTaskAccessible === null || workerTaskAccessible === undefined)
    && import.meta.env.VITE_USE_MOCK !== 'true'
  ) {
    try {
      await getMyTask(item.orderId)
      workerTaskAccessible = true
    } catch (error) {
      const status = (error as { response?: { status?: number } } | null)?.response?.status
      if (status !== 403 && status !== 404) throw error
      workerTaskAccessible = false
    }
  }

  const businessAction = notificationBusinessAction(item, returnTo, roles, {
    orderAccessible: true,
    workerTaskAccessible: workerTaskAccessible ?? undefined
  })
  return { orderAccessible: true, businessAction, orderLocation }
}

export function optionQueryValue(value: LocationQuery[string], values: readonly { value: string }[]) {
  return typeof value === 'string' && values.some((option) => option.value === value) ? value : ''
}
