import { request } from './http'
import { M4_ERROR_MESSAGES } from './m4Errors'
import type { RepairRecordView } from './maintenance'

export type { RepairRecordView }

export interface QualityRepairRecordView extends RepairRecordView {
  workerName?: string | null
}

export interface QualityAttachment {
  id: number
  orderId: number
  fileId: number
  repairRound: number
  type: 'REPORT' | 'REPAIR_BEFORE' | 'REPAIR_AFTER' | 'RESULT' | string
  createdAt: string
  accessUrl: string | null
  accessStatus: 'READY' | 'UNAVAILABLE' | string
  errorMessage: string | null
}

export interface InspectionSubmitPayload {
  expectedVersion: number
  passed: boolean
  reason?: string
}

export interface AcceptanceRecord {
  id: number
  orderId: number
  repairRound: number
  reporterId: number
  passed: boolean
  reason: string | null
  createdAt: string
}

export interface EvaluationSubmitPayload {
  speedScore: number
  attitudeScore: number
  qualityScore: number
  content?: string
}

export interface EvaluationRecord {
  id: number
  orderId: number
  reporterId: number
  workerId: number
  speedScore: number
  attitudeScore: number
  qualityScore: number
  avgScore: number
  content: string | null
  createdAt: string
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export async function submitInspection(
  orderId: number,
  payload: InspectionSubmitPayload
): Promise<AcceptanceRecord> {
  if (USE_MOCK) {
    return {
      id: Date.now(),
      orderId,
      repairRound: 1,
      reporterId: 2001,
      passed: payload.passed,
      reason: payload.reason ?? null,
      createdAt: new Date().toISOString()
    }
  }
  return request<AcceptanceRecord>({
    url: `/orders/${orderId}/inspection`,
    method: 'POST',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 409: '工单已更新，请刷新后确认本轮验收状态' },
    data: payload
  })
}

export async function listAcceptances(orderId: number): Promise<AcceptanceRecord[]> {
  if (USE_MOCK) {
    return [
      {
        id: 1,
        orderId,
        repairRound: 1,
        reporterId: 2001,
        passed: false,
        reason: '水龙头接口仍有渗水',
        createdAt: '2026-12-01T02:00:00Z'
      }
    ]
  }
  return request<AcceptanceRecord[]>({
    url: `/orders/${orderId}/acceptances`,
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}

export async function submitEvaluation(
  orderId: number,
  payload: EvaluationSubmitPayload
): Promise<EvaluationRecord> {
  if (USE_MOCK) {
    const avg = Number(
      ((payload.speedScore + payload.attitudeScore + payload.qualityScore) / 3).toFixed(2)
    )
    return {
      id: Date.now(),
      orderId,
      reporterId: 2001,
      workerId: 101,
      ...payload,
      avgScore: avg,
      content: payload.content ?? null,
      createdAt: new Date().toISOString()
    }
  }
  return request<EvaluationRecord>({
    url: `/orders/${orderId}/evaluation`,
    method: 'POST',
    errorMessageByStatus: { ...M4_ERROR_MESSAGES, 409: '工单已评价或状态已更新，页面将刷新评价信息' },
    data: payload
  })
}

export async function getEvaluation(orderId: number): Promise<EvaluationRecord | null> {
  if (USE_MOCK) {
    return null
  }
  return request<EvaluationRecord | null>({
    url: `/orders/${orderId}/evaluation`,
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}

export async function listOrderRepairRecords(orderId: number): Promise<QualityRepairRecordView[]> {
  if (USE_MOCK) {
    return [
      {
        recordId: 1,
        repairRound: 1,
        workerId: 101,
        workerName: '演示维修人员',
        progress: 'COMPLETED',
        diagnosis: '水龙头阀芯磨损',
        measures: '更换密封垫并试压',
        startedAt: '2026-12-01T01:00:00Z',
        finishedAt: '2026-12-01T01:50:00Z'
      }
    ]
  }
  return request<QualityRepairRecordView[]>({
    url: `/orders/${orderId}/repair-records`,
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}

export async function listOrderAttachments(orderId: number): Promise<QualityAttachment[]> {
  if (USE_MOCK) {
    return []
  }
  return request<QualityAttachment[]>({
    url: `/orders/${orderId}/quality-attachments`,
    method: 'GET',
    errorMessageByStatus: M4_ERROR_MESSAGES
  })
}
