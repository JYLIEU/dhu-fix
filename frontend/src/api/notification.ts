import { request } from './http'
import { M4_ERROR_MESSAGES } from './m4Errors'

export interface NotificationItem {
  id: number
  receiverId: number
  orderId: number | null
  eventKey: string
  type: 'ORDER_PROGRESS' | 'URGE' | 'SLA_ALERT' | 'SYSTEM' | string
  content: string
  read: boolean
  readAt: string | null
  createdAt: string
  orderAccessible?: boolean | null
  orderStatus?: string | null
  workerTaskAccessible?: boolean | null
}

export interface NotificationBatchReadResult {
  updatedCount: number
  unreadCount: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface NotificationListParams {
  unreadOnly?: boolean
  type?: string
  page?: number
  size?: number
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export async function checkNotificationOrderAccess(orderId: number): Promise<void> {
  if (USE_MOCK) return
  await request<unknown>({
    url: `/orders/${orderId}`,
    method: 'GET',
    errorMessageByStatus: {
      ...M4_ERROR_MESSAGES,
      403: '当前工单已无法访问，可查看历史通知',
      404: '当前工单已无法访问，可查看历史通知'
    }
  })
}

export async function listNotifications(
  params: NotificationListParams = {}
): Promise<PageResult<NotificationItem>> {
  if (USE_MOCK) {
    return {
      records: [
        {
          id: 1,
          receiverId: 2001,
          orderId: 1024,
          eventKey: 'sla:reassigned:1024:1:3:ACCEPT_TIMEOUT',
          type: 'SLA_ALERT',
          content: '工单 #1024 因前序接单超时已自动改派给您，请及时接单。',
          read: false,
          readAt: null,
          createdAt: '2026-12-10T08:00:00Z',
          orderAccessible: true,
          orderStatus: 'ASSIGNED',
          workerTaskAccessible: true
        },
        {
          id: 2,
          receiverId: 2001,
          orderId: 1019,
          eventKey: 'order:1019:v6:ACCEPT_RESULT',
          type: 'ORDER_PROGRESS',
          content: '工单 #1019 第 1 轮维修已验收通过。',
          read: true,
          readAt: '2026-12-10T07:10:00Z',
          createdAt: '2026-12-10T06:00:00Z',
          orderAccessible: true,
          orderStatus: 'COMPLETED',
          workerTaskAccessible: false
        }
      ],
      total: 2,
      page: params.page ?? 1,
      size: params.size ?? 20
    }
  }
  return request<PageResult<NotificationItem>>({
    url: '/notifications',
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES,
    params
  })
}

export async function getUnreadCount(): Promise<{ unreadCount: number }> {
  if (USE_MOCK) {
    return { unreadCount: 1 }
  }
  return request<{ unreadCount: number }>({
    url: '/notifications/unread-count',
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}

export async function markNotificationRead(id: number): Promise<NotificationItem> {
  if (USE_MOCK) {
    return {
      id,
      receiverId: 2001,
      orderId: 1024,
      eventKey: 'mock',
      type: 'SLA_ALERT',
      content: '已读消息',
      read: true,
      readAt: new Date().toISOString(),
      createdAt: new Date().toISOString()
    }
  }
  return request<NotificationItem>({
    url: `/notifications/${id}/read`,
    method: 'PATCH',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 404: '找不到该消息，请刷新消息列表' }
  })
}

export async function markNotificationsBatchRead(ids: number[]): Promise<NotificationBatchReadResult> {
  if (USE_MOCK) {
    return { updatedCount: ids.length, unreadCount: 0 }
  }
  return request<NotificationBatchReadResult>({
    url: '/notifications/read-batch',
    method: 'PATCH',
    data: { ids },
    errorMessageByStatus: {
      ...M4_ERROR_MESSAGES,
      400: '请选择有效的未读消息后再操作',
      404: '部分消息不存在或无权操作，请刷新消息列表'
    }
  })
}

export async function markAllNotificationsRead(): Promise<NotificationBatchReadResult> {
  if (USE_MOCK) {
    return { updatedCount: 1, unreadCount: 0 }
  }
  return request<NotificationBatchReadResult>({
    url: '/notifications/read-all',
    method: 'PATCH',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}

export function getUrgeAvailability(orderId: number): Promise<boolean> {
  if (USE_MOCK) return Promise.resolve(true)
  return request<boolean>({
    url: `/orders/${orderId}/urge-availability`,
    method: 'GET',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 503: '暂无法确认催办条件，请刷新后重试' }
  })
}

export async function urgeOrder(orderId: number): Promise<void> {
  if (USE_MOCK) {
    return
  }
  return request<void>({
    url: `/orders/${orderId}/urge`,
    method: 'POST',
    errorMessageByStatus: {
      ...M4_ERROR_MESSAGES,
      409: '当前工单状态不支持催办或暂无可通知的处理人，请刷新后确认进度',
      429: '该工单近期已催办，请稍后再试'
    }
  })
}
