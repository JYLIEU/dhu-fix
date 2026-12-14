import type { LocationQuery, Router } from 'vue-router'
import type { NotificationItem } from '@/api/notification'
import { safeRedirect } from '@/router/authGuard'

export function positiveQueryInteger(value: unknown): number | undefined {
  if (typeof value !== 'string' || !/^\d+$/.test(value)) return undefined
  const parsed = Number(value)
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : undefined
}

export function businessReturnPath(router: Router, value: unknown, roles: string[], routeNames: string[]) {
  const path = safeRedirect(router, value, roles)
  if (!path) return undefined
  const name = router.resolve(path).name
  return typeof name === 'string' && routeNames.includes(name) ? path : undefined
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

export function optionQueryValue(value: LocationQuery[string], values: readonly { value: string }[]) {
  return typeof value === 'string' && values.some((option) => option.value === value) ? value : ''
}
