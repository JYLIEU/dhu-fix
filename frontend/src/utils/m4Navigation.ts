import type { LocationQuery, LocationQueryRaw, Router } from 'vue-router'
import { checkNotificationOrderAccess, type NotificationItem } from '@/api/notification'
import { safeRedirect } from '@/router/authGuard'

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

export function notificationOrderLocation(item: NotificationItem, returnTo: string) {
  if (!item.orderId) return { name: 'notification-center' }
  const event = /^(?:sla:(?:reassigned|remind|escalate|no_candidate|failed):)?(\d+):(\d+):(?:\d+|v\d+:w\d+):(?:ACCEPT_TIMEOUT|REPAIR_TIMEOUT|TO_ASSIGN_REMIND|TO_ACCEPT_REMIND)$/.exec(item.eventKey)
  let round = event && Number(event[1]) === item.orderId ? positiveQueryInteger(event[2]) : undefined
  const acceptance = /^order:(\d+):v\d+:(ACCEPT_RESULT|REQUEST_REWORK)$/.exec(item.eventKey)
  if (item.type === 'ORDER_PROGRESS' && acceptance && Number(acceptance[1]) === item.orderId) {
    // 验收通知的事件键保存工单版本，轮次在服务生成的消息标题中。
    const message = /^工单 #(\d+) 第 (\d+) 轮(维修已验收通过|验收未通过)/.exec(item.content)
    const resultLabel = acceptance[2] === 'ACCEPT_RESULT' ? '维修已验收通过' : '验收未通过'
    if (message && Number(message[1]) === item.orderId && message[3] === resultLabel) {
      round = positiveQueryInteger(message[2])
    }
  }
  return {
    name: 'quality-workbench',
    query: { orderId: item.orderId, repairRound: round, returnTo }
  }
}

export interface ReworkNotificationHistory {
  orderId: number
  repairRound: number
  content: string
  createdAt: string
}

export async function resolveNotificationOrder(item: NotificationItem, returnTo: string): Promise<
  { location: ReturnType<typeof notificationOrderLocation> } | { history: ReworkNotificationHistory }
> {
  const location = notificationOrderLocation(item, returnTo)
  const orderId = item.orderId
  const round = location.query?.repairRound
  const reworkEvent = /^order:(\d+):v\d+:REQUEST_REWORK$/.exec(item.eventKey)
  if (item.type !== 'ORDER_PROGRESS' || !orderId || !round || !reworkEvent || Number(reworkEvent[1]) !== orderId) {
    return { location }
  }

  try {
    await checkNotificationOrderAccess(orderId)
    return { location }
  } catch (error) {
    const status = (error as { response?: { status?: number } } | null)?.response?.status
    if (status !== 403 && status !== 404) throw error
    return { history: { orderId, repairRound: round, content: item.content, createdAt: item.createdAt } }
  }
}

export function optionQueryValue(value: LocationQuery[string], values: readonly { value: string }[]) {
  return typeof value === 'string' && values.some((option) => option.value === value) ? value : ''
}
