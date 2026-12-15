import { request } from './http'
import type { PageResult } from './inventory'

export interface MaintenanceTaskView {
  orderId: number
  orderNo: string
  title: string
  priority: string
  status: string
  version: number
  repairRound: number
  categoryId: number
  locationId: number
  reporterId: number
  workerId: number
  deadline?: string
  phaseStartedAt?: string
  repairRecordId?: number
  progress?: string
  startedAt?: string
}

export interface OrderSnapshot {
  id: number
  reporterId?: number
  workerId?: number
  categoryId: number
  locationId: number
  priority: string
  status: string
  version: number
  repairRound: number
  deadline?: string
}

export interface RepairRecordView {
  recordId: number
  repairRound: number
  workerId: number
  progress: string
  diagnosis?: string
  measures?: string
  startedAt: string
  finishedAt?: string
}

export interface FileInfo {
  fileId: number
  mediaType?: string
  size?: number
}

export function listMyTasks(params: { status?: string; page?: number; size?: number }) {
  return request<PageResult<MaintenanceTaskView>>({
    url: '/maintenance/tasks',
    method: 'get',
    params
  })
}

export function getMyTask(orderId: number) {
  return request<MaintenanceTaskView>({ url: `/maintenance/tasks/${orderId}`, method: 'get' })
}

export function acceptOrder(orderId: number, expectedVersion: number) {
  return request<OrderSnapshot>({
    url: `/orders/${orderId}/accept`,
    method: 'post',
    data: { expectedVersion }
  })
}

export function declineOrder(orderId: number, expectedVersion: number, reason: string) {
  return request<OrderSnapshot>({
    url: `/orders/${orderId}/decline`,
    method: 'post',
    data: { expectedVersion, reason }
  })
}

export function saveRepairProgress(
  orderId: number,
  payload: {
    expectedVersion: number
    progress?: string
    diagnosis?: string
    measures?: string
    fileIds?: number[]
  }
) {
  return request<RepairRecordView>({
    url: `/orders/${orderId}/repair-progress`,
    method: 'post',
    data: payload
  })
}

export function completeRepair(
  orderId: number,
  expectedVersion: number,
  fileIds?: number[],
  content?: { diagnosis?: string; measures?: string }
) {
  return request<OrderSnapshot>({
    url: `/orders/${orderId}/complete`,
    method: 'post',
    data: { expectedVersion, fileIds, ...content }
  })
}

/**
 * 维修照片走 M1 文件服务；本方法只负责上传并返回 fileId。
 */
export function uploadRepairPhoto(file: File) {
  const form = new FormData()
  form.append('file', file)
  return request<FileInfo>({
    url: '/files/upload',
    method: 'post',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
