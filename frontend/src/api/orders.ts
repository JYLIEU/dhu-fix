import { request } from './http'
import type { PageResult } from './inventory'

export interface OrderSnapshot {
  id: number
  reporterId: number
  workerId?: number
  categoryId: number
  locationId: number
  priority: string
  status: string
  version: number
  repairRound: number
  deadline?: string
}

export interface OrderWorkerBrief {
  id: number
  userId: number
  displayName?: string
  capacity: number
  activeCount: number
}

export interface OrderView {
  id: number
  orderNo: string
  reporterId: number
  reporterName?: string
  workerId?: number
  worker?: OrderWorkerBrief | null
  categoryId: number
  locationId: number
  campusId?: number
  title: string
  description?: string
  priority: string
  status: string
  version: number
  repairRound: number
  phaseStartedAt?: string
  deadline?: string
  completedAt?: string
  createdAt: string
  updatedAt: string
}

export interface OrderFlowView {
  id: number
  orderId: number
  version: number
  repairRound: number
  action: string
  fromStatus?: string
  toStatus?: string
  actorUserId?: number
  actorName?: string
  reporterId?: number
  reporterName?: string
  campusId?: number
  oldWorkerId?: number
  oldWorkerName?: string
  newWorkerId?: number
  newWorkerName?: string
  occurredAt: string
  reason?: string
}

export interface OrderAttachmentView {
  id: number
  orderId: number
  fileId: number
  repairRound: number
  type: string
  createdAt: string
}

export interface OrderQuery {
  status?: string
  priority?: string
  categoryId?: number
  keyword?: string
  page?: number
  size?: number
}

export interface CreateOrderPayload {
  title: string
  description?: string
  categoryId: number
  locationId: number
  priority: string
  fileIds?: number[]
  requestKey?: string
}

export interface UpdateOrderPayload {
  title: string
  description?: string
  categoryId: number
  locationId: number
  priority: string
  fileIds?: number[]
  expectedVersion: number
}

export interface OrderActionPayload {
  expectedVersion: number
  reason?: string
  targetWorkerId?: number
}

export type ReviewDecision = 'APPROVE' | 'REJECT' | 'REQUEST_INFO'

export interface OrderDuplicateView {
  id: number
  orderNo: string
  title: string
  status: string
  priority: string
  categoryId: number
  locationId: number
  createdAt: string
  similarity: number
}

export function findDuplicateOrders(params: { title: string; categoryId: number; locationId: number }) {
  return request<OrderDuplicateView[]>({ url: '/orders/duplicates', method: 'get', params })
}

export function createOrder(payload: CreateOrderPayload) {
  return request<OrderSnapshot>({ url: '/orders', method: 'post', data: payload })
}

export function listOrders(params: OrderQuery) {
  return request<PageResult<OrderView>>({ url: '/orders', method: 'get', params })
}

export function getOrder(orderId: number) {
  return request<OrderView>({ url: `/orders/${orderId}`, method: 'get' })
}

export function updateOrder(orderId: number, payload: UpdateOrderPayload) {
  return request<OrderSnapshot>({ url: `/orders/${orderId}`, method: 'put', data: payload })
}

export function listOrderFlows(orderId: number, params?: { page?: number; size?: number }) {
  return request<PageResult<OrderFlowView>>({ url: `/orders/${orderId}/flows`, method: 'get', params })
}

export function listOrderAttachments(orderId: number) {
  return request<OrderAttachmentView[]>({ url: `/orders/${orderId}/attachments`, method: 'get' })
}

export function reviewOrder(orderId: number, expectedVersion: number, decision: ReviewDecision, reason?: string) {
  return request<OrderSnapshot>({
    url: `/orders/${orderId}/review`,
    method: 'post',
    data: { expectedVersion, decision, reason }
  })
}

export function resubmitOrder(orderId: number, payload: OrderActionPayload) {
  return request<OrderSnapshot>({ url: `/orders/${orderId}/resubmit`, method: 'post', data: payload })
}

export function cancelOrder(orderId: number, payload: OrderActionPayload) {
  return request<OrderSnapshot>({ url: `/orders/${orderId}/cancel`, method: 'post', data: payload })
}
