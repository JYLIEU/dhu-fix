import { request } from './http'

export interface DispatchResult {
  assigned: boolean
  workerId?: number
  orderVersion?: number
  outcome: 'ASSIGNED' | 'NO_CANDIDATE' | 'CONFLICT' | 'ALREADY_ACCEPTED' | 'MAX_RETRY_EXCEEDED' | string
}

export interface WorkerCandidate {
  workerId: number
  userId: number
  displayName?: string
  capacity: number
  activeCount: number
  distanceMeters?: number
  proficiency: number
  qualityScore: number
  lastAssignedAt?: string
}

export interface DispatchConfig {
  id: number
  strategy: 'ROUND_ROBIN' | 'LEAST_LOAD' | 'WEIGHTED'
  weightDistance: number
  weightLoad: number
  weightSkill: number
  weightQuality: number
  urgentWeightDistance: number
  urgentWeightLoad: number
  urgentWeightSkill: number
  urgentWeightQuality: number
  version: number
  updatedAt: string
}

export interface BatchDispatchResult {
  orderId: number
  success: boolean
  outcome: string
  workerId?: number
  orderVersion?: number
  message?: string
}

export function batchAutoAssign(items: Array<{ orderId: number; expectedVersion: number }>) {
  return request<BatchDispatchResult[]>({ url: '/dispatch/batch', method: 'post', data: { items } })
}

export function autoAssign(orderId: number, expectedVersion: number) {
  return request<DispatchResult>({
    url: `/orders/${orderId}/dispatch`,
    method: 'post',
    data: { expectedVersion }
  })
}

export function manualAssign(orderId: number, expectedVersion: number, targetWorkerId: number, reason?: string) {
  return request<DispatchResult>({
    url: `/orders/${orderId}/manual-dispatch`,
    method: 'post',
    data: { expectedVersion, targetWorkerId, reason }
  })
}

export function claimOrder(orderId: number, expectedVersion: number) {
  return request<DispatchResult>({
    url: `/orders/${orderId}/claim`,
    method: 'post',
    data: { expectedVersion }
  })
}

export function transferOrder(orderId: number, expectedVersion: number, targetWorkerId: number, reason?: string) {
  return request<DispatchResult>({
    url: `/orders/${orderId}/transfer`,
    method: 'post',
    data: { expectedVersion, targetWorkerId, reason }
  })
}

/** 返修重新派单（M2-A）：仅 REWORK 状态可用，commandId 可选用于幂等重放 */
export function redispatchAfterRework(orderId: number, expectedVersion: number, commandId?: string) {
  return request<DispatchResult>({
    url: `/orders/${orderId}/redispatch`,
    method: 'post',
    data: { expectedVersion, commandId }
  })
}

export function listCandidates(categoryId: number, locationId: number) {  return request<WorkerCandidate[]>({
    url: '/dispatch/candidates',
    method: 'get',
    params: { categoryId, locationId }
  })
}

export function getDispatchConfig() {
  return request<DispatchConfig>({ url: '/admin/dispatch-config', method: 'get' })
}

export function updateDispatchStrategy(strategy: DispatchConfig['strategy']) {
  return request<DispatchConfig>({ url: '/admin/dispatch-config', method: 'put', data: { strategy } })
}

/** 抢单大厅展示项，不含报修人身份信息 */
export interface ClaimableOrder {
  id: number
  orderNo: string
  title: string
  priority: string
  status: string
  version: number
  categoryId: number
  locationId: number
  deadline?: string
  createdAt: string
}

/** 派单评分明细 */
export interface DispatchRecordView {
  id: number
  orderId: number
  dispatchMode: string
  strategy: string
  weightsVersion?: string
  candidateCount?: number
  workerId?: number
  scoreDetail?: string
  outcome: string
  createdAt: string
}

export function listClaimableOrders() {
  return request<ClaimableOrder[]>({ url: '/dispatch/claimable', method: 'get' })
}

export function listDispatchRecords(orderId: number) {
  return request<DispatchRecordView[]>({ url: `/dispatch/records/${orderId}`, method: 'get' })
}
